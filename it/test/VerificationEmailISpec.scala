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

import com.github.tomakehurst.wiremock.client.WireMock.{getRequestedFor, postRequestedFor, putRequestedFor, urlEqualTo}
import org.jsoup.Jsoup
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.mvc.Result
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import stubs.{WireMockStubs, WireMockUtil}
import uk.gov.hmrc.crypto.PlainText
import uk.gov.hmrc.http.SessionKeys
import uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.ApplicationCrypto

import java.net.URLEncoder
import java.util.UUID
import scala.concurrent.Future

class VerificationEmailISpec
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
        "play.http.router"                                                -> "legacy.Routes",
        "metrics.enabled"                                                 -> false,
        "auditing.enabled"                                                -> false,
        "metrics.graphite.enabled"                                        -> false,
        "play.filters.disabled" -> List("uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.SessionCookieCryptoFilter"),
        "microservice.services.auth.port"        -> wireMockServer.port(),
        "microservice.services.preferences.port" -> wireMockServer.port()
      )
      .build()

  private trait Fixture {
    protected lazy val applicationCrypto: ApplicationCrypto =
      app.injector.instanceOf[ApplicationCrypto]

    protected val authToken: String = "Bearer testToken"

    protected def authenticatedRequest[A](request: FakeRequest[A]): FakeRequest[A] =
      request.withSession(SessionKeys.authToken -> authToken)

    protected def encryptAndEncode(value: String): String =
      URLEncoder.encode(
        applicationCrypto.QueryParameterCrypto.encrypt(PlainText(value)).value,
        "UTF-8"
      )

    protected def buildReturnUrlAndLink: (String, String) = {
      val returnUrl      = "http://some/other/url"
      val returnLinkText = "Continue"

      (encryptAndEncode(returnUrl), encryptAndEncode(returnLinkText))
    }

    protected def resendVerificationEmailUrl: String = {
      val (returnUrl, returnLinkText) = buildReturnUrlAndLink
      s"/paperless/resend-verification-email?returnUrl=$returnUrl&returnLinkText=$returnLinkText"
    }

    protected def verificationUrl(token: String): String =
      s"/sa/print-preferences/verification/$token"

    protected def verifyPreferencesPut(): Unit =
      wireMockServer.verify(
        1,
        putRequestedFor(urlEqualTo("/preferences/email"))
      )

    protected def assertResponseContains(
                                          response: Future[Result],
                                          expectedStatus: Int,
                                          expectedContent: Seq[String]
                                        ): String = {
      status(response) mustBe expectedStatus

      val body = contentAsString(response)
      expectedContent.foreach(content => body must include(content))

      body
    }

    protected def assertHomeLink(body: String): Unit = {
      val homeLink = Option(Jsoup.parse(body).getElementById("link-to-home"))

      homeLink.map(_.attr("href")) mustBe Some("/account")
    }

    protected def verifyEmailRequest(
                                      token: String,
                                      expectedStatus: Int,
                                      expectedContent: String*
                                    ): String = {
      val request = authenticatedRequest(FakeRequest(GET, verificationUrl(token)))
      val response = route(app, request).get

      val body = assertResponseContains(response, expectedStatus, expectedContent)
      verifyPreferencesPut()

      body
    }
  }

  "Verification email confirmation" should {

    "confirm that an email has been sent to the user's verification email address" in new Fixture {
      val email = s"${UUID.randomUUID()}@email.com"

      buildAuthStub(withUtr = Some(utr))
      stubWithResponse(
        stubForPreferencesWithResponse,
        "PreferenceResponseOptedIn.json",
        Map("email" -> email)
      )
      stubForPreferencesPendingEmail

      val request  = authenticatedRequest(FakeRequest(POST, resendVerificationEmailUrl))
      val response = route(app, request).get

      assertResponseContains(
        response,
        OK,
        Seq(
          "Verification email sent",
          s"A new email has been sent to $email"
        )
      )

      wireMockServer.verify(1, postRequestedFor(urlEqualTo("/auth/authorise")))
      wireMockServer.verify(1, getRequestedFor(urlEqualTo("/preferences")))
    }
  }

  "Attempt to verify an email" should {

    "display the success message when the verification link is valid" in new Fixture {
      stubForPreferencesPutEmail(OK, "success")

      val body = verifyEmailRequest(
        UUID.randomUUID().toString,
        OK,
        "Email address verified",
        "To read your online tax letters, sign in to HMRC services and select 'Messages'.",
        "Continue to your HMRC online account"
      )

      assertHomeLink(body)
    }

    "display the expiry message when the verification link has expired" in new Fixture {
      stubForPreferencesPutEmail(GONE, "expired_token")

      val body = verifyEmailRequest(
        UUID.randomUUID().toString,
        OK,
        "This link has expired",
        "Continue to your HMRC online account",
        "request a new verification link"
      )

      assertHomeLink(body)
    }

    "display the already verified message when the email has already been verified" in new Fixture {
      stubForPreferencesPutEmail(OK, "already_verified")

      val body = verifyEmailRequest(
        UUID.randomUUID().toString,
        BAD_REQUEST,
        "Email address already verified",
        "You will start getting emails letting you know about your online tax letters.",
        "Continue to your HMRC online account"
      )

      assertHomeLink(body)
    }

    "display the expired old email address message when the user has opted out" in new Fixture {
      stubForPreferencesPutEmail(CONFLICT, "error")

      verifyEmailRequest(
        UUID.randomUUID().toString,
        OK,
        "You've used a link that has now expired",
        "It may have been sent to an old or alternative email address.",
        "Please use the link in the latest verification email sent to your specified email address."
      )
    }

    "reject a malformed verification token without calling the preferences service" in new Fixture {
      val request  = authenticatedRequest(FakeRequest(GET, verificationUrl("not-a-valid-token")))
      val response = route(app, request).get

      status(response) mustBe BAD_REQUEST

      wireMockServer.verify(
        0,
        putRequestedFor(urlEqualTo("/preferences/email"))
      )
    }
  }
}
