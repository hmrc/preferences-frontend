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

import org.scalatest.matchers.must.Matchers
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.mvc.{AnyContentAsEmpty, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import stubs.{WireMockStubs, WireMockUtil}
import uk.gov.hmrc.crypto.PlainText
import uk.gov.hmrc.http.SessionKeys
import uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.ApplicationCrypto
import util.DateTimeUtils

import java.net.URLEncoder
import java.time.format.DateTimeFormatter
import java.time.{LocalDate, ZoneOffset}
import java.util.{Locale, UUID}
import scala.concurrent.Future

trait ManagePaperlessPartialISpecSupport {
  self: TestUser
    & GuiceOneServerPerSuite
    & WireMockUtil
    & WireMockStubs
    & Matchers=>
  

  protected val authToken: String = "Bearer testToken"

  protected val longDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)

  protected lazy val today: LocalDate =
    LocalDate.ofInstant(DateTimeUtils.now, ZoneOffset.UTC)

  protected lazy val todayISO: String =
    DateTimeFormatter.ISO_LOCAL_DATE.format(today)

  protected lazy val todayLong: String =
    longDateFormatter.format(today)
  
  protected lazy val crypto: ApplicationCrypto =
    app.injector.instanceOf[ApplicationCrypto]

  protected def encryptAndEncode(value: String): String =
    URLEncoder.encode(
      crypto.QueryParameterCrypto.encrypt(PlainText(value)).value,
      "UTF-8"
    )

  protected lazy val returnUrlAndLink: (String, String) =
    (
      encryptAndEncode("http://some/other/url"),
      encryptAndEncode("Continue")
    )

  protected def managePaperlessUrl: String = {
    val (returnUrl, returnLinkText) = returnUrlAndLink
    s"/paperless/manage?returnUrl=$returnUrl&returnLinkText=$returnLinkText"
  }

  protected def managePaperlessRequest(
                                        authenticated: Boolean = true
                                      ): FakeRequest[AnyContentAsEmpty.type] = {
    val request = FakeRequest(GET, managePaperlessUrl)

    if (authenticated) {
      request.withSession(SessionKeys.authToken -> authToken)
    } else {
      request
    }
  }

  protected def managePaperlessPage(
                                     authenticated: Boolean = true
                                   ): Future[Result] =
    route(app, managePaperlessRequest(authenticated)).get

  protected def stubPreferences(
                                 fileName: String,
                                 substitutions: Map[String, String] = Map.empty
                               ): Unit =
    stubWithResponse(
      stubForPreferencesWithResponse,
      fileName,
      substitutions
    )

  protected def randomEmail: String =
    s"${UUID.randomUUID().toString}@email.com"

  protected def assertPageRendered(result: Future[Result]): String = {
    status(result) mustBe OK
    contentAsString(result)
  }

  protected def assertContains(body: String, values: String*): Unit =
    values.foreach(value => body must include(value))

  protected def assertDoesNotContain(body: String, values: String*): Unit =
    values.foreach(value => body must not include value)

  protected def assertPendingEmail(body: String, email: String): Unit =
    assertContains(
      body,
      "You need to verify your email address.",
      email,
      s"on $todayLong. Click on the link in the email to verify your email address."
    )

  protected def assertSignUpForPaperless(body: String): Unit =
    assertContains(body, "Sign up for paperless notifications")
}
