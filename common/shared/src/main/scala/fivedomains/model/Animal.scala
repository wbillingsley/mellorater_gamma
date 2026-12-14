package fivedomains.model

import upickle.default.ReadWriter
import java.util.UUID

/** The display style is purely decorative, as placeholder because at the moment we don't have iconography to make animals disinct */
enum DisplayStyle derives ReadWriter:
    case Curls
    case Herringbone
    case Flowers
    case Circles
    case Plaid

object DisplayStyle:
    def random = DisplayStyle.fromOrdinal(scala.util.Random.nextInt(DisplayStyle.values.length))

/** Used internally to track animals etc */
type AnimalId = UUID

object AnimalId {
    def unapply(s:String):Option[AnimalId] = try {
        Option(UUID.fromString(s))
    } catch {
        case _ => None
    }
}


enum Sex derives ReadWriter:
    case Male
    case Female
    case MaleNeutered
    case FemaleNeutered
    case Unspecified

   
   


enum AssessmentFrequency derives ReadWriter:
    case Unspecified
    case Daily
    case Weekly
    case Monthly
    case ThreeMonthly
    case SixMonthly
    case Yearly
    // case Other(s:String)

extension (f:AssessmentFrequency) {
    def prettyString = f match
        case AssessmentFrequency.ThreeMonthly => "Three monthly"
        case AssessmentFrequency.SixMonthly => "Six monthly"
        case _ => f.toString
}

extension (s:Sex) {
    def prettyString = s match
        case Sex.MaleNeutered => "Male neutered"
        case Sex.FemaleNeutered => "Female neutered"
        case _ => s.toString

    /** Species-appropriate term for the animal's sex. Falls back to prettyString for species without specific terms. */
    def prettyString(species:Species):String = (species, s) match
        case (Species.Horse, Sex.Male) => "Colt/stallion"
        case (Species.Horse, Sex.Female) => "Mare (entire)"
        case (Species.Horse, Sex.MaleNeutered) => "Gelding"
        case (Species.Horse, Sex.FemaleNeutered) => "Mare (spayed)"
        case _ => s.prettyString
    
}

case class Animal(
    id:AnimalId, 
    name:String, 
    species:Species,
    breed:String = "",
    sex:Sex = Sex.Unspecified, 
    desexed:Option[Long] = None,
    assessmentFrequency:AssessmentFrequency = AssessmentFrequency.Unspecified,
    display:DisplayStyle = DisplayStyle.random,
    testData:Boolean = false
) derives ReadWriter {

    def displayName = if name.nonEmpty then name else "Unnamed animal"
}


