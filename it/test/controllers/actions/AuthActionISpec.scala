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

package controllers.actions

import com.github.tomakehurst.wiremock.client.WireMock.{status => _, *}
import controllers.routes
import org.mockito.Mockito.{reset, verify, verifyNoInteractions, when}
import org.scalatestplus.mockito.MockitoSugar
import play.api.Application
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.Json
import play.api.mvc.Results
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import repositories.SessionRepository
import uk.gov.hmrc.auth.core.AffinityGroup
import uk.gov.hmrc.auth.core.retrieve.Credentials
import uk.gov.hmrc.http.SessionKeys
import utils.BaseIntegrationSpec

import scala.concurrent.Future

class AuthActionISpec extends BaseIntegrationSpec with MockitoSugar {

  private lazy val sessionRepository = mock[SessionRepository]

  override lazy val app: Application = new GuiceApplicationBuilder()
    .configure(config)
    .overrides(bind[SessionRepository].toInstance(sessionRepository))
    .build()

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(sessionRepository)
  }

  private val authRequest = """{
    "authorise":[],
    "retrieve":["groupIdentifier","affinityGroup","optionalCredentials","credentialRole","allEnrolments"]
  }"""

  private def stubIdentity(
    enrolmentKey: Option[String],
    affinityGroup: AffinityGroup = AffinityGroup.Individual
  ): Unit = {
    val enrolments = enrolmentKey.fold(Json.arr()) { key =>
      Json.arr(
        Json.obj(
          "key"         -> key,
          "identifiers" -> (if (key == testDisaEnrolmentKey)
                              Json.arr(Json.obj("key" -> testZReferenceIdentifierKey, "value" -> testZRef))
                            else Json.arr()),
          "state"       -> testActivatedEnrolmentStatus
        )
      )
    }
    val identity   = Json.obj(
      "groupIdentifier"     -> testGroupId,
      "affinityGroup"       -> affinityGroup.toString,
      "optionalCredentials" -> Json.obj("providerId" -> testCredentialId, "providerType" -> testProviderType),
      "credentialRole"      -> testCredentialRoleUser.toString,
      "allEnrolments"       -> enrolments
    )
    wireMockServer.stubFor(
      post(urlEqualTo("/auth/authorise"))
        .withRequestBody(equalToJson(authRequest))
        .willReturn(okJson(Json.stringify(identity)))
    )
  }

  private def request = FakeRequest(GET, routes.TaskListController.onPageLoad().url)
    .withSession(SessionKeys.authToken -> testBearerToken)

  "Registration affinity authorisation over HTTP" should {
    "allow an Organisation without an enrolment and preserve its identity" in {
      stubIdentity(None, AffinityGroup.Organisation)
      stubTaxEnrolmentSubscriptions()
      when(sessionRepository.keepAlive(testCredentialId)).thenReturn(Future.successful(()))

      val result = app.injector
        .instanceOf[AuthenticatedIdentifierAction]
        .invokeBlock(
          request,
          identified => {
            identified.groupId        shouldBe testGroupId
            identified.credentials    shouldBe Credentials(testCredentialId, testProviderType)
            identified.credentialRole shouldBe testCredentialRoleUser
            Future.successful(Results.Ok)
          }
        )

      status(result) shouldBe OK
      verify(sessionRepository).keepAlive(testCredentialId)
    }

    Seq(
      "no enrolment"    -> None,
      "agent enrolment" -> Some(testAgentEnrolmentKey),
      "DISA enrolment"  -> Some(testDisaEnrolmentKey)
    ).foreach { case (description, enrolmentKey) =>
      s"reject an Individual with $description" in {
        stubIdentity(enrolmentKey)
        val result = app.injector
          .instanceOf[AuthenticatedIdentifierAction]
          .invokeBlock(
            request,
            _ => fail("Protected block was invoked")
          )

        status(result)           shouldBe SEE_OTHER
        redirectLocation(result) shouldBe Some(
          routes.UnsupportedAffinityGroupController.onPageLoad(AffinityGroup.Individual.toString).url
        )
        verifyNoInteractions(sessionRepository)
      }
    }
  }
}
