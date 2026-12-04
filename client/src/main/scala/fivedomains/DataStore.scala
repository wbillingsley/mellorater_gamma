package fivedomains

import scala.collection.mutable
import com.wbillingsley.veautiful.PushVariable

import org.scalajs.dom.window
import window.localStorage 
import window.console

import model.{given, *}

// Pickling library, for stringifying data to store in localStorage
import upickle.default.*
// Automatic writers for case classes
import upickle.default.{ReadWriter => RW, macroRW}
import typings.std.stdStrings.a

import fivedomains.model.Confidence
import java.util.UUID
import com.wbillingsley.veautiful.logging.Logger
import org.scalajs.dom.HttpMethod
import scala.concurrent.Future
import scala.concurrent.ExecutionContext.Implicits.global


// Animal, Confidence, Answer and Assessment now derive ReadWriter directly in the common module,
// so their givens are picked up from their companion objects without redeclaring here.

case class DataBlob(
    acceptedSensitiveTopics:Boolean,
    animalMap:mutable.Map[AnimalId, Animal] = mutable.Map.empty[AnimalId, Animal],
    assessments:mutable.Buffer[Assessment] = mutable.Buffer.empty[Assessment]
)  
 
/** 
 * While we're prototyping, the data store is just held in memory. This will change 
 * - first to saving it in the browser's temporary storage
 * - then to some kind of server solution
 */
object DataStore {

    val acceptedSensitiveTopics = PushVariable(
        Option(localStorage.getItem("acceptedSensitiveTopics")).map(read[Boolean](_)).getOrElse(false)
    ) { value => Router.routeTo(AppRoute.Front) }

    /** Triggered by the accept button on the first use notice */
    def acceptSensitiveTopics(save:Boolean) = 
        if save then localStorage.setItem("acceptedSensitiveTopics", write(true))
        acceptedSensitiveTopics.value = true

    def clearAcceptSensitiveTopics() = 
        localStorage.setItem("acceptedSensitiveTopics", write(false))
        acceptedSensitiveTopics.value = false



    val animalMap:mutable.Map[AnimalId, Animal] =
        val stored = Option(localStorage.getItem("animalMap"))
        stored match {
            case Some(json) =>
                val parsed = read[Map[AnimalId, Animal]](json) 
                parsed.to(mutable.Map)
                
            case None => mutable.Map.empty[AnimalId, Animal] 
        }
    

    def animal(a:AnimalId) = animalMap(a)

    def addAnimal(a:Animal):Animal =
        animalMap(a.id) = a
        localStorage.setItem("animalMap", write(animalMap))
        if !a.testData then pushAnimal(a)
        a

    def nextAnimalId = UUID.randomUUID()

    private val _assessments:mutable.Buffer[Assessment] = 
        val stored = Option(localStorage.getItem("assessments"))
        stored match {
            case Some(json) =>
                try {
                    val parsed = read[Seq[Assessment]](json) 
                    parsed.to(mutable.Buffer)
                } catch {
                    case x:Throwable => 
                        console.error(x)
                        mutable.Buffer.empty
                }
                //mutable.Buffer.empty[Assessment]
            case None => 
                mutable.Buffer.empty[Assessment]
        }
        

    /** Saves a new assessment to memory and JSON */
    def addAssessment(a:Assessment):Unit =
        _assessments.append(a)
        localStorage.setItem("assessments", write(assessments))
        // Re-push the animal first, in case it never made it to the server (the assessment
        // table has a foreign key to it)
        for animal <- animalMap.get(a.animal) if !animal.testData do
            pushAnimal(animal).foreach(_ => pushAssessment(a))

    def addAssessment(animal:AnimalId, situation:Situation, time:Double, answers:Seq[(AnswerValue, Confidence, Option[String])]):Unit =
        addAssessment(Assessment(animal=animal, situation=situation, time=time,
          (for ((ans, conf, note), i) <- answers.zipWithIndex yield i -> Answer(i, ans, conf, note)).toMap
        ))

    def assessments = _assessments.toSeq

    def surveysFor(a:Animal) = assessments.toSeq.filter(_.animal == a.id)

    private val _aiFeedback:mutable.Map[(AnimalId, Double), AiFeedback] =
        val stored = Option(localStorage.getItem("aiFeedback"))
        stored match {
            case Some(json) =>
                try
                    read[Seq[AiFeedback]](json).map(f => (f.animal, f.assessmentTime) -> f).to(mutable.Map)
                catch
                    case x:Throwable =>
                        console.error(x)
                        mutable.Map.empty[(AnimalId, Double), AiFeedback]
            case None => mutable.Map.empty[(AnimalId, Double), AiFeedback]
        }

    def aiFeedbackFor(animal:AnimalId, time:Double):Option[AiFeedback] = _aiFeedback.get((animal, time))

    /** Caches AI-generated feedback locally, keyed by (animal, assessment time) since Assessment
      * has no id of its own. See fivedomains.Ai for where this is generated and pushed to the
      * server.
      */
    def saveAiFeedback(f:AiFeedback):Unit =
        _aiFeedback((f.animal, f.assessmentTime)) = f
        localStorage.setItem("aiFeedback", write(_aiFeedback.values.toSeq))

    // Server sync. localStorage is still the source of truth for the UI; animals, assessments and
    // AI feedback are pushed to the server as they're saved, and syncAll() (on login) backfills
    // anything saved before sync existed or while offline. The server treats every push as
    // idempotent, so re-sending is harmless. Demo (testData) animals stay local.

    /** Best-effort POST; failures are logged rather than thrown, since localStorage still has the data. */
    private def push(path:String, key:String, value:ujson.Value):Future[Unit] =
        Auth.authedRequest(HttpMethod.POST, path, Some(ujson.Obj(key -> value)))
            .map { case Left(msg) => console.warn(s"Sync to $path failed: $msg"); case Right(_) => () }
            .recover { case e => console.warn(s"Sync to $path failed", e) }

    private def pushAnimal(a:Animal) = push("/api/animals", "animal", writeJs(a))

    private def pushAssessment(a:Assessment) = push("/api/assessments", "assessment", writeJs(a))

    def pushAiFeedback(f:AiFeedback) = push("/api/ai-feedback", "feedback", writeJs(f))

    /** Pushes every real animal, then (once they exist server-side) their assessments and AI feedback. */
    def syncAll():Future[Unit] =
        def isReal(id:AnimalId) = animalMap.get(id).exists(!_.testData)
        for
            _ <- Future.sequence(animalMap.values.filter(!_.testData).toSeq.map(pushAnimal))
            _ <- Future.sequence(
                _assessments.toSeq.filter(a => isReal(a.animal)).map(pushAssessment) ++
                _aiFeedback.values.toSeq.filter(f => isReal(f.animal)).map(pushAiFeedback)
            )
        yield ()

    def animals = animalMap.values.toSeq.sortBy(_.id)

    def testAnimals = animalMap.values.filter(_.testData == true).toSeq.sortBy(_.id)

    def realAminals = animalMap.values.filter(_.testData == false).toSeq.sortBy(_.id)

    def hasRealData = animalMap.values.exists(_.testData == false)

    def hasTestData = animalMap.values.exists(_.testData == true)

    /** Delete all stored data */
    def clearAll() =
        _assessments.clear()
        animalMap.clear()
        _aiFeedback.clear()
        localStorage.setItem("assessments", write(assessments))
        localStorage.setItem("animalMap", write(animalMap))
        localStorage.setItem("aiFeedback", write(_aiFeedback.values.toSeq))

    def clearDemoAnimals() =
        // Only keep assessments (and their AI feedback) from non-test animals
        val keepAssessments = _assessments.filter((as) => animalMap.get(as.animal).exists(!_.testData))
        val keepAiFeedback = _aiFeedback.filter((_, f) => animalMap.get(f.animal).exists(!_.testData))
        _assessments.clear()
        _assessments.appendAll(keepAssessments)
        localStorage.setItem("assessments", write(assessments))

        _aiFeedback.clear()
        _aiFeedback.addAll(keepAiFeedback)
        localStorage.setItem("aiFeedback", write(_aiFeedback.values.toSeq))

        val keepAnimals = animalMap.filter((id, a) => !a.testData)
        animalMap.clear()
        animalMap.addAll(keepAnimals)
        localStorage.setItem("animalMap", write(animalMap))

}