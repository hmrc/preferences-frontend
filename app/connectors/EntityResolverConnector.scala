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

package connectors

import _root_.controllers.internal.OptInCohort
import _root_.model.{ Language, PageType, Survey, SurveyType }
import play.api.libs.functional.syntax.*
import play.api.libs.json.*

import java.time.Instant

case class Email(email: String)

object Email {
  implicit val readsEmail: Reads[Email] = Json.reads[Email]
}

sealed trait TermsType

case object GenericTerms extends TermsType

sealed trait PreferencesStatus

case object PreferencesExists extends PreferencesStatus

case object PreferencesCreated extends PreferencesStatus

case object PreferencesFailure extends PreferencesStatus

case class Version(major: Int, minor: Int)

object Version {
  implicit val versionFormat: OFormat[Version] = Json.format[Version]
}

case class OptInPage private (version: Version, cohort: OptInCohort, pageType: PageType)

object OptInPage {
  implicit val optInPageWrites: Writes[OptInPage] = Json.writes[OptInPage]
  def from(cohort: OptInCohort): OptInPage =
    OptInPage(Version(cohort.majorVersion, cohort.minorVersion), cohort, cohort.pageType)

  implicit val optInPageReads: Reads[OptInPage] = ((__ \ "version").read[Version] and
    Reads[OptInCohort](j =>
      (__ \ "cohort").asSingleJson(j) match {
        case JsDefined(value) =>
          value
            .validate[Int]
            .flatMap(v =>
              OptInCohort
                .fromId(v)
                .fold[JsResult[OptInCohort]](
                  JsError(Seq(JsPath -> Seq(JsonValidationError(s"invalid cohort number $value"))))
                )(c => JsSuccess(c))
            )
        case _: JsUndefined => JsError(Seq(JsPath -> Seq(JsonValidationError("missing cohort"))))
      }
    )
    and
    (__ \ "pageType").read[PageType])((ver, cohort, pageType) =>
    if (ver.major == cohort.majorVersion && ver.minor == cohort.minorVersion && cohort.pageType == pageType)
      OptInPage(ver, cohort, pageType)
    else
      throw new IllegalArgumentException("Invalid constructor arguments")
  )
  implicit val optInPageFormat: Format[OptInPage] = Format(optInPageReads, optInPageWrites)
}

case class TermsAccepted(accepted: Boolean, optInPage: Option[OptInPage] = None, surveyType: Option[SurveyType] = None)

object TermsAccepted {
  implicit val format: OFormat[TermsAccepted] = Json.format[TermsAccepted]
}

trait PreferenceStatus
case class PreferenceFound(
  accepted: Boolean,
  email: Option[EmailPreference],
  updatedAt: Option[Instant] = None,
  majorVersion: Option[Int] = None,
  paperless: Option[Boolean],
  surveys: Option[List[Survey]] = None
) extends PreferenceStatus
case class PreferenceNotFound(email: Option[EmailPreference]) extends PreferenceStatus
case class MultiplePreferenceFound() extends PreferenceStatus

sealed case class TermsAndConditionsUpdate(
  generic: Option[TermsAccepted],
  email: Option[String],
  returnUrl: Option[String] = None,
  returnText: Option[String] = None,
  language: Option[Language],
  journey: Option[String] = None
)

object TermsAndConditionsUpdate {
  def from(
    terms: (TermsType, TermsAccepted),
    email: Option[String],
    language: Some[Language],
    journey: Option[String] = None
  ): TermsAndConditionsUpdate =
    terms match {
      case (GenericTerms, accepted) =>
        new TermsAndConditionsUpdate(Some(accepted), email, None, None, language, journey) {}
    }
  def fromLanguage(language: Some[Language]): TermsAndConditionsUpdate =
    new TermsAndConditionsUpdate(None, None, None, None, language) {}

  implicit val writes: Writes[TermsAndConditionsUpdate] = (
    (JsPath \ "generic").write[Option[TermsAccepted]] and
      (JsPath \ "email").write[Option[String]] and
      (JsPath \ "returnUrl").write[Option[String]] and
      (JsPath \ "returnText").write[Option[String]] and
      (JsPath \ "language").write[Option[Language]] and
      (JsPath \ "journey").write[Option[String]]
  )(t => Tuple.fromProductTyped[TermsAndConditionsUpdate](t))
}
