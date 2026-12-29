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

class CheckSettingsISpec
    extends PlaySpec with TestUser with GuiceOneServerPerSuite with ScalaFutures with BeforeAndAfterAll
    with IntegrationPatience with WireMockUtil with WireMockStubs with CheckSettingsISpecSupport {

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

  "Check settings" should {

    "return unauthorized when no credentials are supplied" in {
      val result = checkSettings(authenticated = false)

      status(result) mustBe UNAUTHORIZED
    }

    "render the check settings page for an opted-out customer" in {
      buildAuthStub(withNino = Some(nino))
      stubPreferencesResponse("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(checkSettings())

      assertCheckSettingsPage(body)
    }
  }

  "Check settings for a pending verification" should {

    "display the unverified email address" in {
      val email = randomEmail

      buildAuthStub(withNino = Some(nino))
      stubPreferencesResponse(
        "PreferenceResponsePaperlessEmail.json",
        Map("email" -> email)
      )

      val body = assertPageRendered(checkSettings())

      assertEmailStatus(body, email)
    }

    "display the new pending email address instead of the existing email address" in {
      val existingEmail = randomEmail
      val pendingEmail = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse(
        "PreferenceResponsePendingEmail.json",
        Map(
          "pendingEmail" -> pendingEmail,
          "linkSent"     -> todayISO
        )
      )

      val body = assertPageRendered(checkSettings())

      assertEmailStatus(body, pendingEmail)
      assertDoesNotContain(body, existingEmail)
    }

    "display postal communication details for an opted-out customer" in {
      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(checkSettings())

      assertPostalCommunication(body)
    }
  }

  "Check settings for a verified user" should {

    "display the tax document message and verified email address" in {
      val email = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse(
        "PreferenceResponsePaperlessVerifiedEmail.json",
        Map("email" -> email)
      )

      val body = assertPageRendered(checkSettings())

      assertContains(
        body,
        "Online messages, or post when not available",
        email
      )
    }

    "display the new email address when a change email is pending" in {
      val existingEmail = randomEmail
      val newEmail = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse(
        "PreferenceResponsePaperlessEmail.json",
        Map("email" -> newEmail)
      )

      val body = assertPageRendered(checkSettings())

      assertEmailStatus(body, newEmail)
      assertDoesNotContain(body, existingEmail)
    }

    "display postal communication details when the customer has opted out" in {
      val email = randomEmail

      buildAuthStub(withNino = Some(nino))
      stubPreferencesResponse("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(checkSettings())

      assertDoesNotContain(body, email)
      assertPostalCommunication(body)
    }
  }

  "Check settings for a bounced email" should {

    "display a warning message and the bounced email address" in {
      val email = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse(
        "PreferenceResponsePaperlessBounced.json",
        Map("email" -> email)
      )

      val body = assertPageRendered(checkSettings())

      assertEmailStatus(body, email, statusText = "FAILING")
    }

    "display the new pending email address" in {
      val email = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse(
        "PreferenceResponsePendingEmail.json",
        Map(
          "pendingEmail" -> email,
          "linkSent"     -> todayISO
        )
      )

      val body = assertPageRendered(checkSettings())

      assertEmailStatus(body, email)
    }

    "display postal communication details when the customer has opted out" in {
      val email = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferencesResponse("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(checkSettings())

      assertDoesNotContain(body, email)
      assertPostalCommunication(body)
    }
  }
}
