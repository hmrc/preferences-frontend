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

import java.util.UUID

class ActivateGracePeriodInISpec
    extends PlaySpec with TestUser with GuiceOneServerPerSuite with ScalaFutures with BeforeAndAfterAll
    with IntegrationPatience with WireMockUtil with WireMockStubs with ActivationISpecSupport {

  override def fakeApplication(): Application =
    GuiceApplicationBuilder()
      .configure(
        "controllers.controllers.internal.ActivationController.needsAuth" -> true,
        "Test.activation.gracePeriodInMin"                                -> 10,
        "play.http.router"                                                -> "legacy.Routes",
        "metrics.enabled"                                                 -> false,
        "metrics.graphite.enabled"                                        -> false,
        "play.filters.disabled" -> List(
          "uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.SessionCookieCryptoFilter"
        ),
        "microservice.services.auth.port"        -> wireMockServer.port(),
        "microservice.services.preferences.port" -> wireMockServer.port()
      )
      .build()

  "activate within the grace period" should {

    "return OK for a previously verified customer who subsequently opted out" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOutAfterVerificationWithinGracePeriod()
      stubForPreferencesEmailLanguage
      stubForPreferencesPutEmail(OK, "success")

      val result = activate()

      status(result) mustBe OK

      assertVerificationPage(UUID.randomUUID().toString)
    }

    "return OK for a previously opted-in customer with an unverified email who opted out" in {
      buildAuthStub(withUtr = Some(utr))
      stubForPreferencesStatusOkOptedOutUnverifiedWithinGracePeriod()
      stubForPreferencesEmailLanguage

      val result = activate()

      status(result) mustBe OK
    }
  }
}
