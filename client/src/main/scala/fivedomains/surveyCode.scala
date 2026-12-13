package fivedomains

import com.wbillingsley.veautiful.*
import html.DHtmlComponent
import org.scalajs.dom
import scala.util.{Success, Failure}
import scala.concurrent.ExecutionContext.Implicits.global

/** TEMPORARY, for the external survey: a short pseudonymous code users paste into the survey so a
  * response can be linked to their user record. It's derived from the first 32 bits of their user
  * id, written as 6 characters in the recovery phrase's alphabet (no 0/O/1/I/L), e.g. "B8R-ZH4".
  *
  * To find a code's user in Postgres:
  *   SELECT id, name,
  *          string_agg(substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789', ((n / (31^i)::bigint) % 31)::int + 1, 1), '' ORDER BY i DESC) AS code
  *   FROM (SELECT id, name, ('x' || left(replace(id::text,'-',''), 8))::bit(32)::bigint AS n FROM melluser) u,
  *        generate_series(0, 5) i
  *   GROUP BY id, name;
  */
object SurveyCode {

    private val alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    def forUser(id: java.util.UUID): String =
        var n = java.lang.Long.parseLong(id.toString.take(8), 16)
        val chars = for _ <- 0 until 6 yield
            val c = alphabet((n % 31).toInt)
            n = n / 31
            c
        val code = chars.reverse.mkString
        code.take(3) + "-" + code.drop(3)

    def current: Option[String] = Auth.state.value match
        case AuthState.LoggedIn(u) => Some(forUser(u.id))
        case _ => None

}

/** A read-only "field" showing a code, with a copy-to-clipboard icon button on its right edge,
  * inside one faint outline. The icon briefly turns into a tick once copied.
  * The clipboard API needs a secure context (https or localhost); if it fails, the user can still
  * click the code itself, which selects it all (user-select: all).
  */
case class CodeField(code: String, fontSize: String = "1.15em") extends DHtmlComponent {
    import html.{<, ^}

    val icon = stateVariable("content_copy")

    def copy() =
        dom.window.navigator.clipboard.writeText(code).toFuture.onComplete {
            case Success(_) =>
                icon.value = "check"
                dom.window.setTimeout(() => icon.value = "content_copy", 2000)
            case Failure(_) =>
                icon.value = "error"
                dom.window.setTimeout(() => icon.value = "content_copy", 2000)
        }

    override def render =
        <.span(^.style := "display: inline-flex; align-items: stretch; background: white; border: 1px solid rgba(0, 0, 0, 0.2); border-radius: 0.25em; overflow: hidden; vertical-align: middle;",
            <.span(^.style := s"font-family: monospace; font-size: $fontSize; padding: 0.15em 0.4em; user-select: all; white-space: nowrap; display: flex; align-items: center;", code),
            <.button(
                ^.style := "border: none; border-left: 1px solid rgba(0, 0, 0, 0.2); background: none; padding: 0 0.25em; cursor: pointer; color: inherit; display: flex; align-items: center;",
                ^.attr("title") := "Copy code",
                ^.attr("aria-label") := "Copy code",
                ^.onClick --> copy(),
                <.span(^.cls := "material-symbols-outlined", ^.style := "font-size: 1.2em;", icon.value)
            )
        )
}

/** Shows the current user's survey code. See SurveyCode. */
case class SurveyCodeWidget() extends DHtmlComponent {
    import html.{<, ^}

    override def render = SurveyCode.current match
        case Some(code) =>
            <.div(
                <.p("If you're taking part in our survey, paste this code into it. It links your survey answers to your use of the app without identifying you."),
                <.p(^.style := "text-align: center;", CodeField(code, "1.3em"))
            )
        case None => <.div()
}

/** A slim, one-line version of SurveyCodeWidget for the top of the front page: visible without
  * pushing the animal list far down. See SurveyCode.
  *
  * The app is a column at most 480px wide (index.html), so widening the page doesn't give this
  * any more room. To fit on one line it bleeds 0.5em into the list's side margins, keeps its own
  * padding and gaps tight, and scales its font down on screens narrower than that column (to 12px
  * at the smallest). Below that it wraps rather than cutting anything off.
  */
case class SurveyCodeBanner() extends DHtmlComponent {
    import html.{<, ^}

    override def render = SurveyCode.current match
        case Some(code) =>
            <.div(^.cls := (notice), ^.style := "margin: 0 -0.5em 0.5em -0.5em; padding: 0.5em; font-size: clamp(12px, calc((100vw - 32px) / 30), 15px); display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 0.25em 0.4em;",
                <.span(<.b("Taking part in our survey?"), " Paste in this code:"),
                CodeField(code, "1em")
            )
        case None => <.div()
}
