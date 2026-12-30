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

class ActivateISpec
    extends PlaySpec with TestUser with GuiceOneServerPerSuite with ScalaFutures with BeforeAndAfterAll
    with IntegrationPatience with WireMockUtil with WireMockStubs with ActivationISpecSupport {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "controllers.controllers.internal.ActivationController.needsAuth" -> true,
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

  "activate" should {

    "redirect a new customer with UTR only" in {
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

    "redirect a new customer with UTR and NINO" in {
      buildAuthStub(withUtr = Some(utr), withNino = Some(nino))
      stubForPreferencesStatus()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        PRECONDITION_FAILED,
        expectedRedirect = Some(expectedChooseUrl())
      )
    }

    "redirect a new customer with NINO only" in {
      buildAuthStub(withNino = Some(nino))
      stubForPreferencesStatus()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        PRECONDITION_FAILED,
        expectedRedirect = Some(expectedChooseUrl())
      )
    }

    "return unauthorized when the customer has neither UTR nor NINO" in {
      stubForUnauthorised

      val result = activate()

      status(result) mustBe UNAUTHORIZED
    }

    "return opted-in status for a customer with an unverified email" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOk()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        OK,
        expectedOptedIn = Some(true),
        expectedVerifiedEmail = Some(false)
      )
    }

    "return opted-in status for a customer with a verified email" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkVerified()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        OK,
        expectedOptedIn = Some(true),
        expectedVerifiedEmail = Some(true)
      )
    }

    "return opted-out status for a customer who has opted out" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOut()
      stubForPreferencesEmailLanguage

      val result = activate()

      assertActivationResponse(
        result,
        OK,
        expectedOptedIn = Some(false)
      )
    }

    "return conflict when the supplied email differs from the stored email" in {
      buildAuthStub(withNino = Some(nino))
      stubForPreferencesStatusNotFound()
      stubForPreferencesEmailLanguage

      val encryptedEmail = encryptAndEncode("generic2@test.com")

      val result = activate(
        s"termsAndConditions=generic2&email=$encryptedEmail"
      )

      status(result) mustBe CONFLICT
    }
  }
}
