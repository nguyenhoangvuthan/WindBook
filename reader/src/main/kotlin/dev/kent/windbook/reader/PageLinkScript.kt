package dev.kent.windbook.reader

/**
 * Runs in every EPUB chapter and hands links that stay inside the file to the app. The WebView scrolls to
 * them by itself and never asks Readium, so nothing would remember where the reader came from.
 *
 * It listens in the bubble phase and is added before Readium's own click listener: a tap on a highlight
 * (captured earlier) keeps its meaning, and a handled link does not reach Readium's tap zones.
 * The text follows the same rules as [layoutScript]: no closing tag, no end of a CDATA section.
 */
internal fun pageLinkScript(): String = """
(function(){
function target(url){
 if(url.origin+url.pathname!==location.origin+location.pathname||url.hash.length<2)return null;
 try{return document.getElementById(decodeURIComponent(url.hash.slice(1)));}catch(e){return null;}
}
document.addEventListener('click',function(event){
 if(event.defaultPrevented||!getSelection().isCollapsed||!window.WindBookNotes)return;
 var a=event.target.closest&&event.target.closest('a[href]');
 if(!a)return;
 var href=a.getAttribute('href'),url;
 try{url=new URL(href,location.href);}catch(e){return;}
 if(!target(url))return;
 event.preventDefault();event.stopImmediatePropagation();
 WindBookNotes.follow(href);
});
})();
""".trimIndent()
