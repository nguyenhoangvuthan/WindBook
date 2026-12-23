package dev.kent.windbook.reader

/** A note of the book as plain text. [target] is its place in the book, a publication URL with its fragment. */
data class ReaderNote(val label: String, val text: String, val target: String)

/**
 * Runs in every EPUB chapter and hands two kinds of links to the app.
 *
 * Note markers: a link whose whole text is a short mark (`4`, `[12]`, `*`) and that is raised above the line,
 * or that the book itself types as a note reference. The text around its target is read, also from another
 * file of the book, and shown without leaving the page. Few books type their notes, and their targets are
 * often just the number, so Readium's own footnote support reaches hardly any of them. A mark that opens its
 * own paragraph belongs to a note and leads back, so it is followed. So is any marker without a usable note.
 *
 * Links that stay inside the file: the WebView scrolls to them by itself and never asks Readium, so nothing
 * would remember where the reader came from.
 *
 * It also marks (`data-wb-link`) the links that stand inside running text, which [layoutCss] underlines. Lists of
 * contents, titles and note markers show by their place what they are, and links to the web lead nowhere here.
 *
 * It listens in the bubble phase and is added before Readium's own click listener: a tap on a highlight
 * (captured earlier) keeps its meaning, and a handled link does not reach Readium's tap zones.
 * The text follows the same rules as [layoutScript]: no closing tag, no end of a CDATA section.
 */
internal fun pageLinkScript(): String = """
(function(){
var MARK=/^[\s\[({]*([0-9]{1,4}|[ivxl]{1,6}|[a-z]|[*\u2020\u2021\u00a7\u00b6]{1,4})[\s\])}.:,]*$/i,ARROW=/^[\s\u2190-\u21ff\u23ce\u2b05\ufe0e\ufe0f^]*$/;
var BLOCK='p,li,dd,dt,td,div,aside,section,blockquote,figure,body',LIMIT=3000,busy=false;
var SENTENCE=12,LINKS=5000;
function clean(t){return t.replace(/\s+/g,' ').trim();}
function bare(t){return MARK.test(t)||ARROW.test(t);}
function raised(e){var v=getComputedStyle(e).verticalAlign;return e.localName==='sup'||v==='super'||v==='text-top'||parseFloat(v)>0;}
function label(a){
 var text=clean(a.textContent),e;
 if(typed(a))return text.length<=12&&!/\s/.test(text)?text:null;
 if(!MARK.test(text))return null;
 var block=a.closest(BLOCK),before=document.createRange();
 before.setStart(block,0);before.setEndBefore(a);
 if(!clean(before.toString()))return null;
 for(e=a;e&&clean(e.textContent)===text;e=e.parentElement)if(raised(e))return text;
 for(e=a.firstElementChild;e&&clean(e.textContent)===text;e=e.firstElementChild)if(raised(e))return text;
 return null;
}
function core(t){var m=MARK.exec(t);return m?m[1]:t;}
function plain(e){
 var out='';
 (function walk(n){
  if(n.nodeType===3||n.nodeType===4){out+=n.data.replace(/\s+/g,' ');return;}
  if(n.nodeType!==1||/^(script|style|noscript|template)$/i.test(n.localName))return;
  if(n.localName==='br'){out+='\n';return;}
  if(n.localName==='a'&&ARROW.test(n.textContent))return;
  var block=n.matches(BLOCK);
  if(block)out+='\n\n';
  n.childNodes.forEach(walk);
  if(block)out+='\n\n';
 })(e);
 return out.replace(/ *\n */g,'\n').replace(/\n{3,}/g,'\n\n').replace(/ {2,}/g,' ').trim();
}
function next(e){
 var n=e.nextSibling;
 while(n&&n.nodeType!==1&&!clean(n.data||''))n=n.nextSibling;
 return n&&n.nodeType===1&&n.matches(BLOCK)?plain(n):'';
}
function noteText(doc,id,mark){
 var e=doc.getElementById(id),text='';
 for(var i=0;e&&i<6;i++,e=e.parentElement){
  text=plain(e);
  if(bare(text)){text=next(e);if(text)break;}
  else if(e.matches(BLOCK))break;
  text='';
 }
 var m=/^[\[({]*(\S+?)[\])}.:]*\s+/.exec(text);
 if(m&&core(m[1]).toLowerCase()===core(mark).toLowerCase())text=text.slice(m[0].length);
 text=text.replace(/[\s\u2190-\u21ff\u23ce\u2b05\ufe0e\ufe0f^]+$/,'');
 return text.length<=LIMIT&&!bare(text)?text:'';
}
function inside(url){return url.origin+url.pathname===location.origin+location.pathname;}
function load(url){
 if(inside(url))return Promise.resolve(document);
 return fetch(url.origin+url.pathname).then(function(r){return r.ok?r.text():'';}).then(function(s){
  var d=new DOMParser().parseFromString(s,'application/xhtml+xml');
  return d.getElementsByTagName('parsererror').length?new DOMParser().parseFromString(s,'text/html'):d;
 });
}
function letters(t){return (t.match(/\p{L}/gu)||[]).length;}
function typed(a){return (a.getAttribute('epub:type')||'').split(/\s+/).indexOf('noteref')>=0||a.getAttribute('role')==='doc-noteref';}
function markLinks(){
 var links=document.querySelectorAll('a[href]'),around=new Map();
 if(links.length>LINKS)return;
 links.forEach(function(a){
  var text=clean(a.textContent),block=a.closest(BLOCK);
  if(!text||bare(text)||typed(a)||!block||a.origin!==location.origin||a.closest('h1,h2,h3,h4,h5,h6,nav,[data-wb-head]'))return;
  if(!around.has(block)){
   var own=letters(block.textContent);
   block.querySelectorAll('a[href]').forEach(function(l){own-=letters(l.textContent);});
   around.set(block,own);
  }
  if(around.get(block)>=SENTENCE)a.setAttribute('data-wb-link','');
 });
}
document.addEventListener('DOMContentLoaded',function(){try{markLinks();}catch(e){}});
document.addEventListener('click',function(event){
 if(event.defaultPrevented||!getSelection().isCollapsed||!window.WindBookNotes)return;
 var a=event.target.closest&&event.target.closest('a[href]');
 if(!a)return;
 var href=a.getAttribute('href'),url,id;
 try{url=new URL(href,location.href);id=decodeURIComponent(url.hash.slice(1));}catch(e){return;}
 if(!id||url.origin!==location.origin)return;
 var mark=label(a);
 if(mark===null&&!(inside(url)&&document.getElementById(id)))return;
 event.preventDefault();event.stopImmediatePropagation();
 if(mark===null){WindBookNotes.follow(href);return;}
 if(busy)return;
 busy=true;
 load(url).then(function(d){return noteText(d,id,mark);}).catch(function(){return '';}).then(function(text){
  busy=false;
  if(text)WindBookNotes.note(core(mark),text,href);else WindBookNotes.follow(href);
 });
});
})();
""".trimIndent()
