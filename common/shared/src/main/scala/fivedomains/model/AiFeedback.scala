package fivedomains.model

import upickle.default.ReadWriter

/** A cached AI-generated write-up of an assessment, grouped by welfare domain (keyed by
  * `Domain.toString`, e.g. "Nutrition" -> "..."), plus a short overall summary. Cached
  * client-side (DataStore) and server-side (see server/.../database/AiFeedbacks.scala) so it
  * doesn't need regenerating every time the assessment is viewed.
  *
  * Identified by (animal, assessmentTime) rather than its own id, since Assessment itself has
  * no id -- see Assessment.scala.
  */
case class AiFeedback(
    animal: AnimalId,
    assessmentTime: Double,
    overall: String,
    perDomain: Map[String, String],
    generated: Double
) derives ReadWriter

object AiFeedback {

    /** How an answer's confidence (0 to 1) is described to the AI. The bands match the 1-10
      * scale the prompt used to describe (1-4 low, 5-6 medium, 7-10 high).
      */
    def confidenceLevel(c: Confidence): String =
        if c.value < 0.45 then "low"
        else if c.value < 0.65 then "medium"
        else "high"

    /** The per-assessment user message sent to the AI. Each answer's `confidence` is renamed to
      * `assessorConfidence` (and always included, even at its default) so the AI reads it as the
      * guardian's confidence in their rating, not as a description of the animal's confidence.
      * It is sent as "low", "medium" or "high" -- see prompts/system.md.
      */
    def promptPayload(animal: Animal, assessment: Assessment): ujson.Value =
        val assessmentJs = upickle.default.writeJs(assessment)
        assessmentJs("answers") = ujson.Obj.from(assessment.answers.map { (k, a) =>
            val answerJs = upickle.default.writeJs(a)
            answerJs.obj.remove("confidence")
            answerJs("assessorConfidence") = confidenceLevel(a.confidence)
            k.toString -> answerJs
        })
        ujson.Obj(
            "animal" -> upickle.default.writeJs(animal),
            "assessment" -> assessmentJs
        )

}
