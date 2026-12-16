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

import models.addresslookup.*
import play.api.libs.json.*
import utils.JsonFormatSpec

class AddressLookupResponseJsonSpec extends JsonFormatSpec[AddressLookupResponse] {

  private val address =
    AddressLookupAddress(
      lines = Seq("1 Test Street", "Test Area"),
      town = Some("Test Town"),
      postcode = Some("AA1 1AA")
    )

  override val model: AddressLookupResponse =
    AddressLookupResponse(
      address = address,
      uprn = Some(123456789L)
    )

  override val expectedJsonFromWrites: JsValue =
    Json.obj(
      "address" -> Json.obj(
        "lines"    -> Json.arr(
          "1 Test Street",
          "Test Area"
        ),
        "town"     -> "Test Town",
        "postcode" -> "AA1 1AA"
      ),
      "uprn"    -> 123456789L
    )

  override implicit val format: OFormat[AddressLookupResponse] =
    AddressLookupResponse.format

  "AddressLookupResponse" - {
    "must preserve the third address line and map town separately" in {
      val result = AddressLookupResponse(
        AddressLookupAddress(
          lines = Seq("Line 1", "Line 2", "Line 3"),
          town = Some("Town"),
          postcode = Some("AA1 1AA")
        ),
        uprn = Some(123L)
      ).toLookupAddress

      result.addressLine3 mustBe Some("Line 3")
      result.town mustBe Some("Town")
    }
  }
}
