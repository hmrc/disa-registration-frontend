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

package models.journeydata

import models.addresslookup.LookupAddress
import org.scalacheck.Gen
import org.scalatest.OptionValues
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.must.Matchers
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import play.api.libs.json.Json

class CorrespondenceAddressSpec extends AnyFreeSpec with Matchers with ScalaCheckPropertyChecks with OptionValues {

  "CorrespondenceAddress" - {

    "must serialise and deserialise with all fields present" in {

      val gen = for {
        line1    <- Gen.alphaStr.suchThat(_.nonEmpty)
        line2    <- Gen.alphaStr.suchThat(_.nonEmpty)
        line3    <- Gen.alphaStr.suchThat(_.nonEmpty)
        postCode <- Gen.alphaStr.suchThat(_.nonEmpty)
        uprn     <- Gen.alphaNumStr.suchThat(_.nonEmpty)
        town     <- Gen.alphaStr.suchThat(_.nonEmpty)
      } yield CorrespondenceAddress(
        addressLine1 = Some(line1),
        addressLine2 = Some(line2),
        addressLine3 = Some(line3),
        postCode = Some(postCode),
        uprn = Some(uprn),
        town = Some(town)
      )

      forAll(gen) { address =>
        val json = Json.toJson(address)
        json.validate[CorrespondenceAddress].asOpt.value mustEqual address
      }
    }

    "must serialise and deserialise with empty optional fields" in {

      val address = CorrespondenceAddress()

      val json = Json.toJson(address)

      json.validate[CorrespondenceAddress].asOpt.value mustEqual address
    }

    "must handle partial fields" in {

      val address = CorrespondenceAddress(
        addressLine1 = Some("Line 1"),
        postCode = Some("AB1 2CD")
      )

      val json = Json.toJson(address)

      json.validate[CorrespondenceAddress].asOpt.value mustEqual address
    }

    "must read legacy JSON with no UPRN" in {
      val json = Json.obj(
        "addressLine1" -> "Line 1",
        "postCode"     -> "AB1 2CD"
      )

      json.validate[CorrespondenceAddress].asOpt.value mustEqual CorrespondenceAddress(
        addressLine1 = Some("Line 1"),
        postCode = Some("AB1 2CD")
      )
    }

    "must preserve a legacy addressLine3" in {
      val json = Json.obj(
        "addressLine1" -> "Line 1",
        "addressLine3" -> "Old Town",
        "postCode"     -> "AB1 2CD"
      )

      val address = json.as[CorrespondenceAddress]
      address.addressLine3 mustBe Some("Old Town")
      address.town mustBe None
    }

    "must preserve addressLine3 and town" in {
      val address = CorrespondenceAddress(
        addressLine1 = Some("Line 1"),
        addressLine3 = Some("Line 3")
      )

      val json = Json.toJson(address)
      (json \ "addressVersion").toOption mustBe None
      json.as[CorrespondenceAddress].addressLine3 mustBe Some("Line 3")
    }

    "must retain the UPRN when converting a lookup result" in {
      val lookupAddress = LookupAddress(
        addressLine1 = Some("Line 1"),
        postCode = Some("AB1 2CD"),
        uprn = Some("123456789")
      )

      CorrespondenceAddress.fromLookup(lookupAddress).uprn mustBe Some("123456789")
    }
  }
}
