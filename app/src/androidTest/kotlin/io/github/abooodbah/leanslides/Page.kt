package io.github.abooodbah.leanslides

import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import org.json.JSONObject

/** A rectangle read from the page, in CSS pixels. */
data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    val centreY get() = (top + bottom) / 2

    fun overlaps(other: Box) =
        left < other.right - 0.5 && other.left < right - 0.5 && top < other.bottom - 0.5 && other.top < bottom - 0.5
}

/** Reads real rectangles and computed styles from the reader page. */
object Page {
    /** The rectangle of the first element [selector] matches, or null when it is missing or not drawn. */
    fun box(scenario: ActivityScenario<MainActivity>, selector: String): Box? {
        val found = Reader.js(
            scenario,
            "(function(){var e=document.querySelector(${JSONObject.quote(selector)});if(!e)return null;" +
                "var r=e.getBoundingClientRect();if(r.width<=0||r.height<=0||getComputedStyle(e).visibility==='hidden')return null;" +
                "return {l:r.left,t:r.top,r:r.right,b:r.bottom}})()",
        ) as? JSONObject ?: return null
        return Box(found.getDouble("l"), found.getDouble("t"), found.getDouble("r"), found.getDouble("b"))
    }

    /** The same for an element that has to be there; says what hides it when it is not. */
    fun shownBox(scenario: ActivityScenario<MainActivity>, selector: String): Box =
        box(scenario, selector) ?: throw AssertionError(
            "$selector is not on screen: " + Reader.js(
                scenario,
                "(function(){var e=document.querySelector(${JSONObject.quote(selector)}),d=document.documentElement;if(!e)return 'not in the page';" +
                    "var r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width+' by '+r.height+', display '+s.display+', visibility '+s.visibility+" +
                    "', body '+getComputedStyle(document.body).visibility+', width '+d.clientWidth+', page '+document.readyState+' '+Math.round(performance.now())+' ms, '+" +
                    "d.cloneNode(false).outerHTML})()",
            ),
        )

    fun shown(scenario: ActivityScenario<MainActivity>, selector: String) = box(scenario, selector) != null

    fun width(scenario: ActivityScenario<MainActivity>): Double =
        (Reader.js(scenario, "document.documentElement.clientWidth") as Number).toDouble()

    fun height(scenario: ActivityScenario<MainActivity>): Double =
        (Reader.js(scenario, "window.innerHeight") as Number).toDouble()

    /** A computed style property of the first element [selector] matches (optionally of a pseudo-element). */
    fun style(scenario: ActivityScenario<MainActivity>, selector: String, property: String, pseudo: String = ""): String =
        Reader.js(
            scenario,
            "(function(){var e=document.querySelector(${JSONObject.quote(selector)});" +
                "return e?getComputedStyle(e,${JSONObject.quote(pseudo)}).getPropertyValue(${JSONObject.quote(property)}):'missing'})()",
        ) as String

    /** What a CSS [value] of [property] computes to, for comparing with a theme token. */
    fun resolved(scenario: ActivityScenario<MainActivity>, property: String, value: String): String =
        Reader.js(
            scenario,
            "(function(){var e=document.createElement('i');e.style.setProperty(${JSONObject.quote(property)},${JSONObject.quote(value)});" +
                "document.body.appendChild(e);var r=getComputedStyle(e).getPropertyValue(${JSONObject.quote(property)});e.remove();return r})()",
        ) as String

    /** Shows the page at [dp] CSS pixels wide, as a narrow phone would. */
    fun narrow(scenario: ActivityScenario<MainActivity>, dp: Int) {
        scenario.onActivity { activity ->
            val width = (dp * activity.resources.displayMetrics.density).toInt()
            activity.webViewForTest!!.layoutParams = FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        Reader.waitFor(scenario, "document.documentElement.clientWidth === $dp")
    }

    fun setLanguage(scenario: ActivityScenario<MainActivity>, language: String) {
        Reader.js(scenario, "document.getElementById('settingsButton').click()")
        Reader.js(scenario, "document.querySelector('input[name=settings-language][value=$language]').click()")
        Reader.waitFor(scenario, "document.documentElement.lang === '$language'")
        Reader.js(scenario, "document.getElementById('settingsClose').click()")
        Reader.waitFor(scenario, "document.getElementById('settingsPanel').hidden")
    }

    /**
     * Controls (buttons, fields, links) that are drawn, outside the slide, with
     * no accessible name or a target smaller than [minimum] in either direction.
     * [within] limits the search to one part of the page.
     */
    fun badControls(scenario: ActivityScenario<MainActivity>, within: String, minimum: Int): String =
        Reader.js(
            scenario,
            "JSON.stringify((function(){var out=[];document.querySelectorAll(${JSONObject.quote(within)}).forEach(function(root){" +
                "root.querySelectorAll('button, input:not([type=radio]), a[href]').forEach(function(el){" +
                "if(el.closest('.slide, .visually-hidden'))return;var r=(el.tagName==='INPUT'&&el.closest('label')||el).getBoundingClientRect();if(!r.width||!r.height)return;" +
                "var s=getComputedStyle(el);if(s.visibility==='hidden')return;" +
                "var name=(el.getAttribute('aria-label')||'').trim();" +
                "if(!name&&el.getAttribute('aria-labelledby'))name=(document.getElementById(el.getAttribute('aria-labelledby'))||{textContent:''}).textContent.trim();" +
                "if(!name&&el.labels&&el.labels.length)name=el.labels[0].textContent.trim();" +
                "if(!name)name=(el.textContent||'').trim();" +
                "var label=el.id||el.className||el.tagName;" +
                "if(!name)out.push('no name: '+label);" +
                "if(Math.min(r.width,r.height)<$minimum-0.5)out.push('small: '+label+' '+Math.round(r.width)+'x'+Math.round(r.height));" +
                "})});return out})())",
        ) as String

    /**
     * Elements of the interface (not the slide, the thumbnails and the text
     * kept for screen readers only) whose text is clipped or that reach past
     * the page's edges.
     */
    fun overflow(scenario: ActivityScenario<MainActivity>): String =
        Reader.js(
            scenario,
            "JSON.stringify((function(){var out=[],W=document.documentElement.clientWidth;" +
                "document.querySelectorAll('body *').forEach(function(el){" +
                "if(el.closest('#stage, #thumbs, .visually-hidden'))return;var r=el.getBoundingClientRect();" +
                "if(!r.width||!r.height)return;var s=getComputedStyle(el);if(s.visibility==='hidden')return;" +
                "if(el.children.length===0&&el.textContent.trim()&&s.textOverflow!=='ellipsis'&&el.scrollWidth>el.clientWidth+1&&s.overflowX!=='visible')" +
                "out.push('clipped '+(el.id||el.className)+': '+el.textContent.trim().slice(0,30));" +
                "if(r.right>W+1||r.left<-1)out.push('outside '+(el.id||el.className||el.tagName)+' '+Math.round(r.left)+'..'+Math.round(r.right));" +
                "});return out})())",
        ) as String
}
