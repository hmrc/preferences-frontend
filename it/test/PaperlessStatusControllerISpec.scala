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
import scala.concurrent.Future


class PaperlessStatusControllerISpec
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

    lazy val paperlessStatusUrl: String = {
      val returnUrl = encryptAndEncode("http://some/other/url")
      val returnLinkText = encryptAndEncode("Continue")

      s"/paperless/status?returnUrl=$returnUrl&returnLinkText=$returnLinkText"
    }

    def authenticatedRequest: FakeRequest[AnyContentAsEmpty.type] =
      FakeRequest(GET, paperlessStatusUrl)
        .withSession(SessionKeys.authToken -> "Bearer testToken")

    def authenticatedResponse(): Future[Result] = {
      buildAuthStub(withUtr = Some(utr))

      route(app, authenticatedRequest).get
    }

    def stubPaperlessStatus(
                             statusName: String,
                             email: Option[String] = None
                           ): Unit = {

      val emailJson = email.fold("") { address =>
        s"""
           |,
           |"email": {
           |  "email": "$address",
           |  "isVerified": ${statusName != "EMAIL_NOT_VERIFIED"},
           |  "hasBounces": ${statusName == "BOUNCED_EMAIL"},
           |  "mailboxFull": false
           |}
           |""".stripMargin
      }

      stubForPreferencesWithResponse(
        s"""
           |{
           |  "termsAndConditions": {
           |    "generic": {
           |      "accepted": true,
           |      "majorVersion": 3,
           |      "paperless": true
           |    }
           |  },
           |  "status": {
           |    "name": "$statusName",
           |    "category": "ACTION_REQUIRED"
           |  }
           |  $emailJson,
           |  "digital": true
           |}
           |""".stripMargin
      )
    }

    def assertStatus(response: Future[Result], expectedStatus: String): Unit = {
      status(response) mustBe OK
      contentAsString(response) must include(expectedStatus)
      contentAsString(response) must include("url")
    }
  }

  "/paperless/status" should {

    "return 401 when no auth is found" in new Fixture {
      val response = route(app, FakeRequest(GET, paperlessStatusUrl)).get

      status(response) mustBe UNAUTHORIZED
    }

    "return 200 when a request meets the required confidence level" in new Fixture {
      buildAuthStub(withUtr = Some(utr), confidenceLevel = 50)
      stubForPreferencesNotFound

      val response = route(app, authenticatedRequest).get

      status(response) mustBe OK
    }

    "return 401 when a request doesn't contain the correct affinityGroup type" in new Fixture {
      stubForUnauthorised

      val response = route(app, authenticatedRequest).get

      status(response) mustBe UNAUTHORIZED
    }

    "return NewCustomer status when no preference is found" in new Fixture {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesNotFound

      val response = route(app, authenticatedRequest).get

      assertStatus(response, "NEW_CUSTOMER")
    }

    "return Paper status when preference status is PAPER" in new Fixture {
      stubPaperlessStatus("PAPER")

      val response = authenticatedResponse()

      assertStatus(response, "PAPER")
    }

    "return EmailNotVerified status when email is not verified" in new Fixture {
      stubPaperlessStatus(
        "EMAIL_NOT_VERIFIED",
        Some("test@test.com")
      )

      val response = authenticatedResponse()

      assertStatus(response, "EMAIL_NOT_VERIFIED")
    }

    "return BouncedEmail status when email has bounced" in new Fixture {
      stubPaperlessStatus(
        "BOUNCED_EMAIL",
        Some("test@test.com")
      )

      val response = authenticatedResponse()

      assertStatus(response, "BOUNCED_EMAIL")
    }

    "return Alright status when preference status is ALRIGHT" in new Fixture {
      stubPaperlessStatus("ALRIGHT")

      val response = authenticatedResponse()

      assertStatus(response, "ALRIGHT")
    }

    "return NoEmail status when preference status is NO_EMAIL" in new Fixture {
      stubPaperlessStatus("NO_EMAIL")

      val response = authenticatedResponse()

      assertStatus(response, "NO_EMAIL")
    }

    "return ReOptIn status when preference status is RE_OPT_IN" in new Fixture {
      stubPaperlessStatus("RE_OPT_IN")

      val response = authenticatedResponse()

      assertStatus(response, "RE_OPT_IN")
    }

    "return ReOptInModified status when preference status is RE_OPT_IN_MODIFIED" in new Fixture {
      stubPaperlessStatus("RE_OPT_IN_MODIFIED")

      val response = authenticatedResponse()

      assertStatus(response, "RE_OPT_IN_MODIFIED")
    }

    "return 500 when preference response does not contain a status" in new Fixture {
      buildAuthStub(withUtr = Some(utr))

      stubForPreferencesWithResponse(
        """
          |{
          |  "termsAndConditions": {
          |    "generic": {
          |      "accepted": true,
          |      "majorVersion": 3
          |    }
          |  },
          |  "digital": true
          |}
          |""".stripMargin
      )

      val response = route(app, authenticatedRequest).get

      status(response) mustBe INTERNAL_SERVER_ERROR
      contentAsString(response) must include(
        "Couldn't get status for preference"
      )
    }
  }
}

