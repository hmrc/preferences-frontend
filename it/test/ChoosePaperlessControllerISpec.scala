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

import connectors.PreferencesConnector
import controllers.internal.IPage57
import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.{ IntegrationPatience, ScalaFutures }
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import play.api.Application
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.test.Helpers.*
import stubs.{ WireMockStubs, WireMockUtil }
import uk.gov.hmrc.domain.SaUtr
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.http.HeaderCarrierConverter
import utils.FileLoader

import java.util.UUID
import scala.concurrent.ExecutionContext.Implicits.*

class ChoosePaperlessControllerISpec
    extends PlaySpec with GuiceOneServerPerSuite with ScalaFutures with IntegrationPatience with BeforeAndAfterAll
    with WireMockUtil with WireMockStubs with ChoosePaperlessControllerISpecSupport {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "play.filters.csrf.header.bypassHeaders.Csrf-Token"               -> "nocheck",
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

  "ChoosePaperlessController" should {

    "create a preference with the specified cohort" in {
      val utr = SaUtr(UUID.randomUUID().toString)
      buildAuthStub(withUtr = Some(utr))

      val email = testEmail
      val queryString = hostContextQueryString(Some(IPage57))

      stubForOptIn

      val stubResponse =
        FileLoader.readAndSubstitute(
          "PreferenceResponseOptedIn.json",
          Map(
            "email"        -> email,
            "pendingEmail" -> email
          )
        )

      stubForPreferencesWithResponse(stubResponse)

      val request =
        choosePaperlessRequest(queryString, validOptInForm(email))

      implicit val hc: HeaderCarrier =
        HeaderCarrierConverter.fromRequest(request)

      val result = route(app, request).get

      status(result) mustBe SEE_OTHER

      val preferencesConnector =
        app.injector.instanceOf[PreferencesConnector]

      val preferencesResponse =
        preferencesConnector.getPreferences().futureValue

      preferencesResponse mustBe defined
      preferencesResponse.get.termsAndConditions("generic").majorVersion.get mustBe
        IPage57.majorVersion
      preferencesResponse.get.email.get.pendingEmail.get mustBe email
    }

    "return unauthorised when no authentication token is supplied" in {
      val queryString = hostContextQueryString(Some(IPage57))

      val request =
        choosePaperlessRequest(
          queryString,
          validOptInForm(),
          authenticated = false
        )

      val result = route(app, request).get

      status(result) mustBe UNAUTHORIZED
    }

    "not redirect after submitting an opt-in without an email address" in {
      val utr = SaUtr(UUID.randomUUID().toString)
      buildAuthStub(withUtr = Some(utr))

      val formData =
        validOptInForm() -- Seq("email.main", "email.confirm")

      val request =
        choosePaperlessRequest(
          hostContextQueryString(Some(IPage57)),
          formData
        )

      val result = route(app, request).get

      status(result) must not be SEE_OTHER
    }

    "not redirect when terms and conditions have not been accepted" in {
      val utr = SaUtr(UUID.randomUUID().toString)
      buildAuthStub(withUtr = Some(utr))

      val formData = validOptInForm() - "accept-tc"

      val request =
        choosePaperlessRequest(
          hostContextQueryString(Some(IPage57)),
          formData
        )

      val result = route(app, request).get

      status(result) must not be SEE_OTHER
    }

    "not redirect when no opt-in choice is supplied" in {
      val utr = SaUtr(UUID.randomUUID().toString)
      buildAuthStub(withUtr = Some(utr))

      val formData = validOptInForm() - "opt-in"

      val request =
        choosePaperlessRequest(
          hostContextQueryString(Some(IPage57)),
          formData
        )

      val result = route(app, request).get

      status(result) must not be SEE_OTHER
    }
  }
}
