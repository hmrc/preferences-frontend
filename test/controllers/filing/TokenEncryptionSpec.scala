/*
 * Copyright 2023 HM Revenue & Customs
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

package controllers.filing

import com.typesafe.config.{ Config, ConfigFactory, ConfigValue, ConfigValueFactory }

import java.time.Instant
import org.scalatestplus.play.PlaySpec
import org.scalatestplus.play.guice.GuiceOneAppPerSuite
import play.api.{ Application, Configuration }
import play.api.inject.guice.GuiceApplicationBuilder
import uk.gov.hmrc.crypto.{ Crypted, PlainText }
import uk.gov.hmrc.domain.SaUtr

import java.net.{ URLDecoder, URLEncoder }
import java.time.temporal.ChronoUnit
import java.util
import java.util.Base64

class TokenEncryptionSpec extends PlaySpec {

  private val config: Config = ConfigFactory
    .load()
    .withValue(
      "sso.encryption.key",
      ConfigValueFactory.fromAnyRef("P5xsJ9Nt+quxGZzB4DeLfw==")
    )
    .withValue(
      "sso.encryption.previousKeys",
      ConfigValueFactory.fromIterable(util.Arrays.asList("P5xsJ9Nt+quxGZzB4DeLfw=="))
    )

  private val configuration = Configuration(config)
  //  override def fakeApplication(): Application =
//    new GuiceApplicationBuilder()
//      .configure(
//        "sso.encryption.key"          -> "P5xsJ9Nt+quxGZzB4DeLfw==",
//        "sso.encryption.previousKeys" -> Seq.empty
//      )
//      .build()
  val crypto: TokenEncryption = new TokenEncryption(configuration)
  "Token decryption" should {
    "decrypt a valid token" in {
      val validToken = s"utr:1797344738093"

      val encryptedToken = URLEncoder.encode(crypto.crypto.encrypt(PlainText(validToken)).value, "UTF-8")

      println(new String(Base64.getDecoder.decode("P5xsJ9Nt+quxGZzB4DeLfw==")))
      println(s"encryptedToken $encryptedToken")
      println(s"encryptedToken ${PlainText(validToken).value}")

      crypto.decryptToken(encryptedToken, 5).utr must be(SaUtr("utr"))
    }

    "decrypt a valid unencoded token" in {
      val validToken = s"cjsajjdajdas:${Instant.now().toEpochMilli}"
      val encryptedToken = crypto.crypto.encrypt(PlainText(validToken))

      crypto.decryptToken(encryptedToken.value, 5).utr must be(SaUtr("cjsajjdajdas"))
    }

    "decrypt token with slashes and plus chars" in {
      val encoded = "vK%2Bps%2FoV3CYFc0fgzd1ZiBIUu%2FQ%2FVmAeDNcUkgRs%2BTE%3D"
      val token = URLDecoder.decode(encoded, "UTF-8")
      crypto.crypto.decrypt(Crypted(token)).value mustBe "cjsajjdajdas:1379068252455"
    }

    "fail with expired token" in {
      val expiredToken = s"utr:${Instant.now().minus(6, ChronoUnit.MINUTES).toEpochMilli}"
      val encryptedToken = URLEncoder.encode(crypto.crypto.encrypt(PlainText(expiredToken)).value, "UTF-8")

      intercept[TokenExpiredException] {
        crypto.decryptToken(encryptedToken, 5)
      }
    }

    "fail with corrupted token" in {
      intercept[SecurityException] {
        crypto.decryptToken("invalid", 5)
      }
    }
  }

}
