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

import com.github.tomakehurst.wiremock.client.WireMock.{getRequestedFor, postRequestedFor, urlEqualTo}
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.mvc.{AnyContentAsEmpty, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import stubs.{WireMockStubs, WireMockUtil}
import uk.gov.hmrc.crypto.PlainText
import uk.gov.hmrc.http.SessionKeys
import uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.ApplicationCrypto

import java.net.URLEncoder
import java.util.UUID
import scala.concurrent.Future

class PaperlessWarningPartialISpec
  extends PlaySpec
    with TestUser
    with GuiceOneServerPerSuite
    with ScalaFutures
    with IntegrationPatience
    with WireMockUtil
    with WireMockStubs {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "controllers.controllers.internal.ActivationController.needsAuth" -> false,
        "play.http.router" -> "legacy.Routes",
        "metrics.enabled" -> false,
        "auditing.enabled" -> false,
        "metrics.graphite.enabled" -> false,
        "play.filters.disabled" -> List(
          "uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.SessionCookieCryptoFilter"
        ),
        "microservice.services.auth.port" -> wireMockServer.port(),
        "microservice.services.preferences.port" -> wireMockServer.port()
      )
      .build()

  trait Fixture {

    protected lazy val applicationCrypto: ApplicationCrypto =
      app.injector.instanceOf[ApplicationCrypto]

    private def encryptAndEncode(value: String): String =
      URLEncoder.encode(
        applicationCrypto.QueryParameterCrypto.encrypt(PlainText(value)).value,
        "UTF-8"
      )

    lazy val paperlessWarningUrl: String = {
      val returnUrl = encryptAndEncode("http://some/other/url")
      val returnLinkText = encryptAndEncode("Continue")

      s"/paperless/warnings?returnUrl=$returnUrl&returnLinkText=$returnLinkText"
    }

    def authenticatedRequest: FakeRequest[AnyContentAsEmpty.type] =
      FakeRequest(GET, paperlessWarningUrl)
        .withSession(SessionKeys.authToken -> "Bearer testToken")

    def authenticatedResponse(): Future[Result] = {
      buildAuthStub(withUtr = Some(utr))
      route(app, authenticatedRequest).get
    }

    def stubPreferenceFixture(
                               fixture: String,
                               properties: Map[String, String] = Map.empty
                             ): Unit =
      stubWithResponse(
        stubForPreferencesWithResponse,
        fixture,
        properties
      )

    def verifyConnectorCalls(): Unit = {
      wireMockServer.verify(
        1,
        postRequestedFor(urlEqualTo("/auth/authorise"))
      )
      wireMockServer.verify(
        1,
        getRequestedFor(urlEqualTo("/preferences"))
      )
    }

    def assertWarningDisplayed(
                                response: Future[Result],
                                expectedMessage: String
                              ): Unit = {
      status(response) mustBe OK
      contentAsString(response) must include(expectedMessage)
      header("X-Opted-In-Email", response) mustBe Some("true")
      verifyConnectorCalls()
    }

    def assertNoWarning(response: Future[Result]): Unit = {
      status(response) mustBe OK
      contentAsString(response) mustBe ""
      verifyConnectorCalls()
    }
  }

  "Paperless warnings partial" should {

    "return unauthorized when no credentials are supplied" in new Fixture {
      stubForUnauthorised

      val response =
        route(app, FakeRequest(GET, paperlessWarningUrl)).get

      status(response) mustBe UNAUTHORIZED
    }

    "return not found when the user has no preferences" in new Fixture {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesNotFound

      val response =
        route(app, authenticatedRequest).get

      status(response) mustBe NOT_FOUND
      verifyConnectorCalls()
    }
  }

  "Paperless warnings partial for verification pending" should {

    "display a verification warning for an unverified email" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      stubPreferenceFixture(
        "PreferenceResponseOptedIn.json",
        Map("email" -> email)
      )

      val response = authenticatedResponse()

      assertWarningDisplayed(
        response,
        "Verify your email address for paperless notifications"
      )
    }

    "have no warning when the user verifies their email" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      stubPreferenceFixture(
        "PreferenceResponsePaperlessVerifiedEmail.json",
        Map("email" -> email)
      )

      val response = authenticatedResponse()

      assertNoWarning(response)
      header("X-Opted-In-Email", response) mustBe Some("true")
    }

    "have no warning when the user opts out" in new Fixture {
      stubPreferenceFixture("PreferenceResponseOptedOut.json")

      val response = authenticatedResponse()

      assertNoWarning(response)
      header("X-Opted-In-Email", response) mustBe Some("false")
    }

    "display a verification warning when the user changes their email" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      stubPreferenceFixture(
        "PreferenceResponseOptedIn.json",
        Map("email" -> email)
      )

      val response = authenticatedResponse()

      assertWarningDisplayed(
        response,
        "Verify your email address for paperless notifications"
      )
    }
  }

  "Paperless warnings partial for a bounced unverified email address" should {

    "display a bounced email warning" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      stubPreferenceFixture(
        "PreferenceResponsePaperlessBounced.json",
        Map("email" -> email)
      )

      val response = authenticatedResponse()

      assertWarningDisplayed(
        response,
        "There's a problem with your paperless notification emails"
      )
    }

    "display an inbox full warning" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      stubPreferenceFixture(
        "PreferenceResponseInboxFull.json",
        Map("email" -> email)
      )

      val response = authenticatedResponse()

      assertWarningDisplayed(
        response,
        "Your inbox is full"
      )
    }
  }

  "Paperless warnings partial for opted out user" should {

    "return an empty response" in new Fixture {
      stubPreferenceFixture("PreferenceResponseOptedOut.json")

      val response = authenticatedResponse()

      assertNoWarning(response)
      header("X-Opted-In-Email", response) mustBe Some("false")
    }
  }

  "Paperless warnings partial for a bounced verified email address" should {

    "display a bounced email warning" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      stubPreferenceFixture(
        "PreferenceResponsePaperlessBounced.json",
        Map("email" -> email)
      )

      val response = authenticatedResponse()

      assertWarningDisplayed(
        response,
        "There's a problem with your paperless notification emails"
      )
    }
  }
}

