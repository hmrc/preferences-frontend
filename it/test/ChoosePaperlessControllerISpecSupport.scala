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

import controllers.internal.OptInCohort
import model.HostContext
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.mvc.AnyContentAsFormUrlEncoded
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import stubs.{WireMockStubs, WireMockUtil}
import uk.gov.hmrc.http.SessionKeys

trait ChoosePaperlessControllerISpecSupport {
  self: GuiceOneServerPerSuite
    & WireMockUtil
    & WireMockStubs =>

  protected val authToken: String = "Bearer testToken"

  protected val testEmail: String = "test@foo.com"

  protected def hostContextQueryString(
                                        cohort: Option[OptInCohort]
                                      ): String =
    HostContext.hostContextBinder.unbind(
      "anyValName",
      HostContext(
        returnUrl = "foo&value",
        returnLinkText = "bar",
        cohort = cohort
      )
    )

  protected def choosePaperlessRequest(
                                        queryString: String,
                                        formData: Map[String, String],
                                        authenticated: Boolean = true
                                      ): FakeRequest[AnyContentAsFormUrlEncoded] = {
    val request =
      FakeRequest(POST, s"/paperless/choose?$queryString")
        .withFormUrlEncodedBody(formData.toSeq*)
        .withHeaders(
          "Content-Type" -> "application/x-www-form-urlencoded",
          "Csrf-Token" -> "nocheck"
        )

    if (authenticated) {
      request.withSession(SessionKeys.authToken -> authToken)
    } else {
      request
    }
  }

  protected def validOptInForm(
                                email: String = testEmail
                              ): Map[String, String] =
    Map(
      "opt-in" -> "true",
      "email.main" -> email,
      "email.confirm" -> email,
      "emailVerified" -> "true",
      "accept-tc" -> "true"
    )

  protected def validOptOutForm: Map[String, String] =
    Map("opt-in" -> "false")

  protected def validReOptInForm(
                                  email: String = testEmail
                                ): Map[String, String] =
    validOptInForm(email) ++ Map(
      "emailAlreadyStored" -> "true"
    )
}

