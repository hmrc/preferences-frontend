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

import org.jsoup.Jsoup
import org.scalatest.matchers.must.Matchers
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.mvc.{AnyContentAsEmpty, Cookie, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import stubs.{WireMockStubs, WireMockUtil}
import uk.gov.hmrc.crypto.PlainText
import uk.gov.hmrc.http.SessionKeys
import uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.ApplicationCrypto

import java.net.URLEncoder
import scala.concurrent.Future

trait ActivationISpecSupport {
  self: TestUser
    & GuiceOneServerPerSuite
    & WireMockUtil
    & WireMockStubs
    & Matchers  =>

  protected val applicationCrypto: ApplicationCrypto =
    app.injector.instanceOf[ApplicationCrypto]

  protected val authToken: String = "Bearer testToken"

  protected val returnUrl: String = "/test/return/url"
  protected val returnLinkText: String = "Continue"

  protected def encryptAndEncode(value: String): String =
    URLEncoder.encode(
      applicationCrypto.QueryParameterCrypto.encrypt(PlainText(value)).value,
      "UTF-8"
    )

  protected def activationUrl(extraParams: String = ""): String = {
    val base =
      s"/paperless/activate?returnUrl=${encryptAndEncode(returnUrl)}" +
        s"&returnLinkText=${encryptAndEncode(returnLinkText)}"

    if (extraParams.isEmpty) base else s"$base&$extraParams"
  }

  protected def activationRequest(
                                   extraParams: String = "",
                                   languageCookie: Option[String] = None
                                 ): FakeRequest[AnyContentAsEmpty.type] = {
    val request =
      FakeRequest(PUT, activationUrl(extraParams))
        .withSession(SessionKeys.authToken -> authToken)

    languageCookie.fold(request) { language =>
      request.withCookies(Cookie("PLAY_LANG", language))
    }
  }

  protected def activate(
                          extraParams: String = "",
                          languageCookie: Option[String] = None
                        ): Future[Result] =
    route(app, activationRequest(extraParams, languageCookie)).get

  protected def assertActivationResponse(
                                          result: Future[Result],
                                          expectedStatus: Int,
                                          expectedOptedIn: Option[Boolean] = None,
                                          expectedVerifiedEmail: Option[Boolean] = None,
                                          expectedRedirect: Option[String] = None
                                        ): Unit = {

    val json = contentAsJson(result)

    (json \ "optedIn").asOpt[Boolean] mustBe expectedOptedIn
    (json \ "verifiedEmail").asOpt[Boolean] mustBe expectedVerifiedEmail
    (json \ "redirectUserTo").asOpt[String] mustBe expectedRedirect
  }

  protected def expectedChooseUrl(includeSurvey: Boolean = true): String = {
    val base =
      s"http://localhost:9024/paperless/choose?" +
        s"returnUrl=${encryptAndEncode(returnUrl)}" +
        s"&returnLinkText=${encryptAndEncode(returnLinkText)}"

    if (includeSurvey) {
      s"$base&survey=hrcOMaf19lUfbNYcQ9B7mA%3D%3D"
    } else {
      base
    }
  }

  protected def assertVerificationPage(
                                        verificationToken: String
                                      ): Unit = {
    val request =
      FakeRequest(
        GET,
        s"/sa/print-preferences/verification/$verificationToken"
      ).withSession(SessionKeys.authToken -> authToken)

    val response = route(app, request).get

    status(response) mustBe OK

    val body = contentAsString(response)

    body must (
      include("Email address verified") and
        include(
          "To read your online tax letters, sign in to HMRC services and select &#x27;Messages&#x27;."
        ) and
        include("Continue to your HMRC online account")
      )

    Jsoup.parse(body)
      .getElementById("link-to-home")
      .toString must include("/account")
  }
}

