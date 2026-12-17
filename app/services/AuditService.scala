/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package services

import com.google.inject.Inject
import config.FrontendAppConfig
import models.audit.EnrolmentSubmittedEventPayload
import models.journeydata.JourneyData
import models.requests.{DataRequest, IdentifierRequest}
import models.submission.SubmissionResult
import play.api.Logging
import play.api.libs.json.*
import repositories.SessionRepository
import services.AuditTypes.*
import uk.gov.hmrc.auth.core.CredentialRole
import uk.gov.hmrc.auth.core.retrieve.Credentials
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.audit.AuditExtensions
import uk.gov.hmrc.play.audit.http.connector.AuditResult.*
import uk.gov.hmrc.play.audit.http.connector.{AuditConnector, AuditResult}
import uk.gov.hmrc.play.audit.model.ExtendedDataEvent
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NonFatal

class AuditService @Inject() (
  connector: AuditConnector,
  appConfig: FrontendAppConfig,
  sessionRepository: SessionRepository
)(implicit ec: ExecutionContext)
    extends Logging {

  def auditNewEnrolmentStarted[A](
    request: IdentifierRequest[A],
    journeyData: JourneyData
  )(implicit hc: HeaderCarrier): Future[Unit] = {
    val data = Json.obj(
      EventData.providerType.toString           -> request.credentials.providerType,
      EventData.internalRegistrationId.toString -> journeyData.enrolmentId,
      EventData.credId.toString                 -> request.credentials.providerId,
      EventData.credentialRole.toString         -> request.credentialRole.toString,
      EventData.groupId.toString                -> request.groupId,
      EventData.journeyType.toString            -> EventData.startEnrolment.toString
    )

    val event = createAuditEvent(EnrolmentStarted, data)
    connector.sendExtendedEvent(event).map(logResponse(_, EnrolmentStarted.toString))
  }

  def auditContinuation[A](request: DataRequest[A], sectionName: String): Future[Unit] = {
    implicit val hc: HeaderCarrier =
      HeaderCarrierConverter.fromRequestAndSession(request, request.session)

    sessionRepository
      .upsertAndMarkAuditEventSent(request.credentials.providerId)
      .flatMap {
        case true =>
          sendContinuationAudit(request, sectionName)
            .recover { case NonFatal(e) =>
              logger.warn(s"auditContinuation failed for groupId: [${request.groupId}]", e)
            }

        case false =>
          Future.successful(())
      }
      .recover { case NonFatal(e) =>
        logger.warn(s"auditContinuation failed for groupId: [${request.groupId}]", e)
      }
  }

  private def sendContinuationAudit[A](
    request: DataRequest[A],
    sectionName: String
  )(implicit hc: HeaderCarrier): Future[Unit] = {
    val data = Json.obj(
      EventData.providerType.toString           -> request.credentials.providerType,
      EventData.internalRegistrationId.toString -> request.journeyData.enrolmentId,
      EventData.credId.toString                 -> request.credentials.providerId,
      EventData.credentialRole.toString         -> request.credentialRole.toString,
      EventData.groupId.toString                -> request.groupId,
      EventData.groupName.toString              -> request.journeyData.businessVerification
        .flatMap(_.companyName)
        .getOrElse("unknown"),
      EventData.journeyType.toString            -> EventData.continueEnrolment.toString,
      EventData.continuingSection.toString      -> sectionName
    )

    val event = createAuditEvent(EnrolmentStarted, data)
    connector.sendExtendedEvent(event).map(logResponse(_, EnrolmentStarted.toString))
  }

  def auditEnrolmentSubmission(
    status: SubmissionResult,
    credentials: Credentials,
    credentialRole: CredentialRole,
    journeyData: JourneyData,
    failureReason: Option[String]
  )(implicit hc: HeaderCarrier): Future[Unit] = {
    val baseData = Json.obj(
      EventData.providerType.toString           -> credentials.providerType,
      EventData.internalRegistrationId.toString -> journeyData.enrolmentId,
      EventData.credId.toString                 -> credentials.providerId,
      EventData.credentialRole.toString         -> credentialRole.toString,
      EventData.submissionStatus.toString       -> status.toString,
      EventData.groupId.toString                -> journeyData.groupId,
      EventData.groupName.toString              -> journeyData.businessVerification.flatMap(_.companyName).getOrElse("unknown")
    )

    val auditData: JsObject =
      failureReason match {
        case Some(reason) => baseData ++ Json.obj(EventData.failureReason.toString -> reason)
        case None         =>
          val maybeLiaisonOfficerAndSignatoryCountsWhenSuccess =
            if (status == SubmissionResult.Success) {
              liaisonOfficerAndSignatoryCounts(journeyData)
            } else {
              Json.obj()
            }

          baseData ++ maybeLiaisonOfficerAndSignatoryCountsWhenSuccess ++ Json.obj(
            EventData.payload.toString -> EnrolmentSubmittedEventPayload.fromJourneyData(journeyData)
          )
      }

    val event = createAuditEvent(EnrolmentSubmitted, auditData)
    connector.sendExtendedEvent(event).map(logResponse(_, EnrolmentSubmitted.toString))
  }

  private def liaisonOfficerAndSignatoryCounts(journeyData: JourneyData): JsObject =
    Json.obj(
      EventData.numberLiaisonOfficers.toString -> journeyData.liaisonOfficers.fold(0)(_.liaisonOfficers.size),
      EventData.numberSignatories.toString     -> journeyData.signatories.fold(0)(_.signatories.size)
    )

  private def createAuditEvent(audit: Audit, auditData: JsValue)(implicit hc: HeaderCarrier): ExtendedDataEvent =
    ExtendedDataEvent(
      auditSource = appConfig.appName,
      auditType = audit.toString,
      tags = getAuditTags,
      detail = auditData
    )

  private def getAuditTags(implicit hc: HeaderCarrier): Map[String, String] =
    AuditExtensions
      .auditHeaderCarrier(hc)
      .toAuditTags()

  private def logResponse(result: AuditResult, auditType: String): Unit = result match {
    case Success         => logger.info(s"$auditType audit successful")
    case Failure(err, _) => logger.warn(s"$auditType Audit Error, message: $err")
    case Disabled        => logger.warn(s"$auditType failure - auditing disabled")
  }
}

object AuditTypes extends Enumeration {
  type Audit = Value
  val EnrolmentSubmitted, EnrolmentStarted = Value
}

object EventData extends Enumeration {
  type Data = Value
  val providerType, credId, credentialRole, groupId, submissionStatus, failureReason, payload, journeyType,
    internalRegistrationId, continuingSection, startEnrolment, continueEnrolment, groupName, numberLiaisonOfficers,
    numberSignatories = Value
}
