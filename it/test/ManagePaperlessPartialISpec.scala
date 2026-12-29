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

import org.scalatest.concurrent.{ IntegrationPatience, ScalaFutures }
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.test.Helpers.*
import stubs.{ WireMockStubs, WireMockUtil }
import uk.gov.hmrc.emailaddress.EmailAddress

class ManagePaperlessPartialISpec
    extends PlaySpec with TestUser with GuiceOneServerPerSuite with ScalaFutures with IntegrationPatience
    with WireMockUtil with WireMockStubs with ManagePaperlessPartialISpecSupport {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "play.http.router"         -> "legacy.Routes",
        "metrics.enabled"          -> false,
        "auditing.enabled"         -> false,
        "metrics.graphite.enabled" -> false,
        "play.filters.disabled" -> List(
          "uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.SessionCookieCryptoFilter"
        ),
        "microservice.services.auth.port"        -> wireMockServer.port(),
        "microservice.services.preferences.port" -> wireMockServer.port()
      )
      .build()

  "Manage Paperless partial" should {

    "return unauthorised when no credentials are supplied" in {
      val result = managePaperlessPage(authenticated = false)

      status(result) mustBe UNAUTHORIZED
    }

    "display the sign-up details when no digital preference is set" in {
      buildAuthStub(withNino = Some(nino))

      val body = assertPageRendered(managePaperlessPage())

      assertSignUpForPaperless(body)
      assertDoesNotContain(body, "You need to verify")
    }

    "display the sign-up details when the user has opted out" in {
      buildAuthStub(withNino = Some(nino))
      stubPreferences("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(managePaperlessPage())

      assertSignUpForPaperless(body)
      assertDoesNotContain(body, "You need to verify")
    }
  }

  "Manage Paperless partial for a pending verification email" should {

    "display the email verification details" in {
      val email = randomEmail

      buildAuthStub(withNino = Some(nino))
      stubPreferences(
        "PreferenceResponseOptedIn.json",
        Map("email" -> email)
      )

      val body = assertPageRendered(managePaperlessPage())

      assertContains(body, "You need to verify")
      assertContains(body, email)
    }

    "display the pending email details after a subsequent email change" in {
      val newEmail = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferences(
        "PreferenceResponsePendingEmail.json",
        Map(
          "pendingEmail" -> newEmail,
          "linkSent"     -> todayISO
        )
      )

      val body = assertPageRendered(managePaperlessPage())

      assertPendingEmail(body, newEmail)
    }
  }

  "Manage Paperless partial for a verified user" should {

    "display the verified email details" in {
      val email = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferences(
        "PreferenceResponsePaperlessVerifiedEmail.json",
        Map("email" -> email)
      )

      val body = assertPageRendered(managePaperlessPage())

      assertContains(
        body,
        EmailAddress(email).obfuscated.value,
        "Email address for HMRC digital communications"
      )
      assertDoesNotContain(body, "You need to verify")
    }

    "display pending email details when the verified user changes their email" in {
      val newEmail = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferences(
        "PreferenceResponsePendingEmail.json",
        Map(
          "pendingEmail" -> newEmail,
          "linkSent"     -> todayISO
        )
      )

      val body = assertPageRendered(managePaperlessPage())

      assertPendingEmail(body, newEmail)
    }

    "display sign-up details when the user has opted out" in {
      buildAuthStub(withNino = Some(nino))
      stubPreferences("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(managePaperlessPage())

      assertSignUpForPaperless(body)
    }
  }

  "Manage Paperless partial for a bounced verification email" should {

    "display the bounced email details" in {
      val email = randomEmail

      buildAuthStub(withUtr = Some(utr))
      stubPreferences(
        "PreferenceResponsePaperlessBounced.json",
        Map("email" -> email)
      )

      val body = assertPageRendered(managePaperlessPage())

      assertContains(body, email, "You need to verify", "The email telling you how to do this", "Use a different email address")
    }

    "display sign-up details when the user has opted out" in {
      buildAuthStub(withUtr = Some(utr))
      stubPreferences("PreferenceResponseOptedOut.json")

      val body = assertPageRendered(managePaperlessPage())

      assertSignUpForPaperless(body)
    }
  }
}
