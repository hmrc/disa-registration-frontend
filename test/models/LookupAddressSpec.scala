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

package models

import models.addresslookup.LookupAddress
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.must.Matchers
import play.api.libs.json.*

class LookupAddressSpec extends AnyFreeSpec with Matchers {

  "LookupAddress" - {
    "read a legacy third line as a third line" in {
      val legacy = Json.obj(
        "addressLine1" -> "Line 1",
        "addressLine3" -> "Old Town",
        "postCode"     -> "AA1 1AA"
      )

      val address = legacy.as[LookupAddress]
      address.addressLine3 mustBe Some("Old Town")
      address.town mustBe None
    }

    "preserve a genuine third line and town" in {
      val address = LookupAddress(addressLine3 = Some("Line 3"), town = Some("Town"))
      val json    = Json.toJson(address)

      (json \ "addressVersion").toOption mustBe None
      json.as[LookupAddress].addressLine3 mustBe Some("Line 3")
      json.as[LookupAddress].town mustBe Some("Town")
    }
  }
}
