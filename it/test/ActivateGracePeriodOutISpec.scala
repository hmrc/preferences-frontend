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

import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.{ IntegrationPatience, ScalaFutures }
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.test.Helpers.*
import stubs.{ WireMockStubs, WireMockUtil }

import java.util.UUID

class ActivateGracePeriodOutISpec
    extends PlaySpec with TestUser with GuiceOneServerPerSuite with ScalaFutures with BeforeAndAfterAll
    with IntegrationPatience with WireMockUtil with WireMockStubs with ActivationISpecSupport {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "controllers.controllers.internal.ActivationController.needsAuth" -> true,
        "activation.gracePeriodInMin"                                     -> 0,
        "play.http.router"                                                -> "legacy.Routes",
        "metrics.enabled"                                                 -> false,
        "auditing.enabled"                                                -> false,
        "metrics.graphite.enabled"                                        -> false,
        "play.filters.disabled" -> List(
          "uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.SessionCookieCryptoFilter"
        ),
        "microservice.services.auth.port"        -> wireMockServer.port(),
        "microservice.services.preferences.port" -> wireMockServer.port()
      )
      .build()

  "activate after the grace period" should {

    "redirect an opted-out customer without an email using the survey" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOut()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        PRECONDITION_FAILED,
        expectedRedirect = Some(expectedChooseUrl())
      )
    }

    "redirect without the survey when the preferences response already contains a survey" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOutWithSurvey()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        PRECONDITION_FAILED,
        expectedRedirect = Some(expectedChooseUrl(includeSurvey = false))
      )
    }

    "return OK for an opted-in customer with an unverified email" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOk()
      stubForPreferencesEmailLanguage

      val result = activate()

      status(result) mustBe OK
    }

    "return OK and allow email verification for an opted-in customer with a verified email" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkVerified()
      stubForPreferencesEmailLanguage
      stubForPreferencesPutEmail(OK, "success")

      val result = activate()

      status(result) mustBe OK

      assertVerificationPage(UUID.randomUUID().toString)
    }

    "return precondition failed for a previously verified customer who subsequently opted out" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOutAfterVerification()
      stubForPreferencesEmailLanguage
      stubForPreferencesPutEmail(OK, "success")

      val result = activate()

      status(result) mustBe PRECONDITION_FAILED

      assertVerificationPage(UUID.randomUUID().toString)
    }

    "return precondition failed for a previously opted-in customer with an unverified email who opted out" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOut()
      stubForPreferencesEmailLanguage

      val result = activate()

      status(result) mustBe PRECONDITION_FAILED
    }

    "return precondition failed & not include an existing survey when redirecting a new customer" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatus()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        PRECONDITION_FAILED,
        expectedRedirect = Some(expectedChooseUrl())
      )
    }

    "set the language preference from the cookie when no preference exists" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkVerified()
      stubForPreferencesEmailLanguage
      stubForPreferencesPutEmail(OK, "success")

      val result = activate(languageCookie = Some("cy"))

      status(result) mustBe OK

      assertVerificationPage(UUID.randomUUID().toString)
    }
  }
}
