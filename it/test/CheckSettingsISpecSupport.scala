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
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.mvc.{AnyContentAsEmpty, Result}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import stubs.{WireMockStubs, WireMockUtil}
import uk.gov.hmrc.crypto.PlainText
import uk.gov.hmrc.http.SessionKeys
import uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.ApplicationCrypto
import util.DateTimeUtils
import utils.FileLoader

import java.net.URLEncoder
import java.time.format.DateTimeFormatter
import java.time.{LocalDate, ZoneOffset}
import java.util.UUID
import scala.concurrent.Future

trait CheckSettingsISpecSupport {
  self: TestUser & GuiceOneServerPerSuite & WireMockUtil & WireMockStubs & Matchers =>

  protected val todayISO: String =
    DateTimeFormatter.ISO_LOCAL_DATE.format(
      LocalDate.ofInstant(DateTimeUtils.now, ZoneOffset.UTC)
    )

  protected def applicationCrypto: ApplicationCrypto =
    app.injector.instanceOf[ApplicationCrypto]
  
  protected def encryptAndEncode(value: String): String =
    URLEncoder.encode(
      applicationCrypto.QueryParameterCrypto.encrypt(PlainText(value)).value,
      "UTF-8"
    )
    
  protected lazy val testUrl: String = encryptAndEncode("http://some/other/url")
  protected def checkSettingsUrl: String =
    s"/paperless/check-settings?returnUrl=$testUrl" + s"&returnLinkText=${encryptAndEncode("Continue")}"

  protected def checkSettingsRequest(
    authenticated: Boolean = true
  ): FakeRequest[AnyContentAsEmpty.type] = {
    val request = FakeRequest(GET, checkSettingsUrl)

    if (authenticated) {
      request.withSession(SessionKeys.authToken -> "Bearer testToken")
    } else {
      request
    }
  }

  protected def checkSettings(
    authenticated: Boolean = true
  ): Future[Result] =
    route(app, checkSettingsRequest(authenticated)).get

  protected def stubPreferencesResponse(
    fileName: String,
    substitutions: Map[String, String] = Map.empty
  ): Unit = {
    val response =
      if (substitutions.isEmpty) {
        FileLoader.read(fileName)
      } else {
        FileLoader.readAndSubstitute(fileName, substitutions)
      }

    stubForPreferencesWithResponse(response)
  }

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

  protected def assertEmailStatus(
    body: String,
    email: String,
    statusText: String = "UNVERIFIED"
  ): Unit =
    assertContains(body, statusText, email, "Fix this")

  protected def assertPostalCommunication(body: String): Unit =
    assertContains(body, "Post")

  protected def assertCheckSettingsPage(body: String): Unit = {
    val document = Jsoup.parse(body)

    document.getElementById("saCheckSettings").text() mustBe "Check your settings"

    document
      .getElementsByClass("govuk-summary-list__actions")
      .first()
      .getElementsByTag("a")
      .first()
      .attr("href") must include("/paperless/choose")
  }
}
