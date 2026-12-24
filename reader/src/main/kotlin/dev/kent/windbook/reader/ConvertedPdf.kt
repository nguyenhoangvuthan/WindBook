package dev.kent.windbook.reader

/**
 * EPUBs that calibre made from a PDF through pdftohtml carry the PDF's lines as paragraphs: sentences cut in
 * two, the header and number of each printed page inside the text, and every cell of a contents list, table or
 * formula on a line of its own. `flow` finds these from the texts of neighbouring paragraphs, and
 * [convertedPdfCss] lets the pieces share lines again.
 *
 * It runs only in chapters that name pdftohtml as their generator. In other books the same signs are verse,
 * dialogue, code and index entries. Like [layoutScript] it adds attributes only, and a shadow tree that holds
 * no text, so the text, saved positions and highlights stay as they are, and nothing changes while the original
 * formatting is kept.
 *
 * Marks in `data-wb-flow`: `first` and `join` (`tight` after a hyphen) for one sentence, `start` and `on` for one
 * contents entry, `cells` and `cell` for loose cells, `page` for a printed page's header or number between
 * paragraphs and `gap` for one inside a sentence. The order of table cells is lost in the file and stays lost.
 *
 * `tools/converted-pdf/survey.py` runs `flow` from this file over a folder of books.
 */
internal fun convertedPdfScript(): String = """
(function(){
function flow(texts){
 var n=texts.length,mark=new Array(n).fill(''),seen={};
 var END=/[.!?:;\u2026]["'\u201d\u2019)\]\u00bb]*$/,CODE=/[{}=<>\\$|~]|;$|\w_\w|\w\(\)|^\s*[#\/*@]|\w\.\w+\(|^\s*\w+\(|https?:|www\./;
 var OPEN=/(?:,|\s(?:a|an|the|of|and|or|to|in|on|at|by|for|with|from|that|as|is|are|was|were|be|than|its|their|this|these|c\u1ee7a|l\u00e0|v\u00e0|nh\u1eefng|c\u00e1c|m\u1ed9t|cho|v\u1edbi|trong|kh\u00f4ng|\u0111\u01b0\u1ee3c|m\u00e0|\u0111\u1ec3|r\u1eb1ng|s\u1ebd|\u0111\u00e3|v\u1ec1|\u1edf))$/i;
 var INDEX=/,\s*\d+(?:[\s,\u2013-]+\d+)*$/,LABEL=/(?:Chapter|Figure|Fig\.|Table|Section|Ch\u01b0\u01a1ng|H\u00ecnh|B\u1ea3ng|%|and|or|to|in|of)\s[\d.]+$/i;
 function num(t){return /^(?:\d{1,4}|[ivxlc]{1,7})$/i.test(t);}
 function key(t){return t.replace(/\d+/g,'').replace(/\s+/g,' ').trim().toLowerCase();}
 // A numbered title in capitals beside a page number is a running header even when the chapter has only one.
 var TITLE=/^\d{1,2}(?:\.\d{1,2})+\s[^\p{Ll}]*\p{Lu}{3}[^\p{Ll}]*$/u;
 function entries(a,b){var E=/^\p{Ll}.*,\s["\u201c]?\p{Lu}/u;var SEE=/[,.]\s(?:see|xem)\s/i;return a.length<=100&&b.length<=100&&(E.test(a)&&E.test(b)||SEE.test(a)&&(SEE.test(b)||INDEX.test(b)));}
 function prose(t){return t.length>=40&&t.split(' ').length>=6&&!CODE.test(t);}
 function cut(a,b){
  if(!prose(a)||END.test(a)||!/^[\p{L}\d"'\u201c\u2018(\u00ab]/u.test(b)||CODE.test(b)||!/\p{L}{2}/u.test(b)||INDEX.test(b)&&b.length<90||/\d,?$/.test(a)&&!LABEL.test(a)||entries(a,b))return false;
  if(/^\p{Ll}/u.test(b))return !/^[a-z][.)]\s/.test(b);
  return OPEN.test(a)&&/\p{Ll}/u.test(b)&&!/^\d+\.\d/.test(b)&&!/^[a-z\d][.)]\s/i.test(b)&&!(b.length<=90&&seen[key(b)]>1);
 }
 function folio(t){var a=/\D\s(\d{1,4})$/.exec(t),b=/^(\d{1,4})\s\D/.exec(t);return Math.max(a?+a[1]:0,b?+b[1]:0);}
 function header(t,i){
  if(!/\p{L}{3}/u.test(t)||/^[\u2022*-]|\/\/|[.,;:!?#@]$|[\w@#]\(|\s[#@]|\.\s?\.|^(?:\d+\s)?(?:Figure|Fig\.|Table|Listing|Example|H\u00ecnh|B\u1ea3ng)\s|^(?:warning|caution|important|note|tip|l\u01b0u \u00fd|ch\u00fa \u00fd)s?$/i.test(t)||CODE.test(t.replace(/\|/g,'')))return false;
  return seen[key(t)]>1||TITLE.test(t)&&(num(texts[i-1]||'')||num(texts[i+1]||''));
 }
 // Printed pages of one section are two or more apart; "Case 2" and "Case 3" are titles.
 var folios={},counted={};
 texts.forEach(function(t){
  if(!t||t.length>90)return;var k=key(t);if(!k)return;seen[k]=(seen[k]||0)+1;
  var f=folio(t);if(!f)return;if(k in folios&&f-folios[k]<2)counted[k]=true;folios[k]=f;
 });
 // 1. A printed page's header and number between two passages.
 for(var i=1;i<n-1;i++){
  if(mark[i]||texts[i]===null||!texts[i]||texts[i].length>90)continue;
  var j=i,nums=0,heads=0;
  while(j<n&&j-i<3&&texts[j]!==null&&texts[j]&&texts[j].length<=90&&!(j>i&&prose(texts[j]))){
   if(num(texts[j]))nums++;
   else if(header(texts[j],j)){heads++;if(folio(texts[j])&&!counted[key(texts[j])])nums++;}
   else break;
   j++;
  }
  if(nums===1&&heads<=1&&j<n&&texts[i-1]&&texts[j]&&texts[i-1].length>=40&&texts[j].length>=40&&(heads||cut(texts[i-1],texts[j]))){
   for(var k=i;k<j;k++)mark[k]='page';
   i=j-1;
  }
 }
 // 2. Contents: number, title and page on lines of their own, at least three entries in a row.
 var SEC=/^(?:\d{1,2}(?:\.\d+)*\.?|[A-Z](?:\.\d+)+)$/;
 function entry(i){
  var j=i,t=texts;if(!t[j]||mark[j])return 0;
  var sec=SEC.test(t[j]);if(sec)j++;
  if(!t[j]||mark[j]||t[j].length>120||!/\p{L}{3}/u.test(t[j])||CODE.test(t[j]))return 0;
  if(/\s\d{1,4}$/.test(t[j]))return sec?j+1-i:0;
  if(/[.!?:;,]$/.test(t[j]))return 0;
  j++;
  if(t[j]&&!mark[j]&&num(t[j]))return j+1-i;
  return 0;
 }
 for(i=0;i<n;i++){
  var at=[],p=i,len;while(p<n&&(len=entry(p))){at.push([p,len]);p+=len;}
  if(at.length>=3){at.forEach(function(e){if(e[1]>1){mark[e[0]]='start';for(var k=1;k<e[1];k++)mark[e[0]+k]='on';}else mark[e[0]]='line';});i=p-1;}
 }
 // 3. Loose cells of a table or a formula.
 function cell(t){return t.length<=12||t.length<=30&&t.replace(/[^\p{L}]/gu,'').length*3<=t.length&&t.split(' ').every(function(w){return w.length<=8;});}
 for(i=0;i<n;i++){
  var q=i,digits=0;
  while(q<n&&texts[q]&&!mark[q]&&cell(texts[q])&&!/[{};]/.test(texts[q])&&!/^(?:end|else|begin|do|then)$/i.test(texts[q])){if(/^[\p{Sc}]?[-\u2212+(]?[\d.,]+[%)]?$|^[^\p{L}]+$|^\p{L}$/u.test(texts[q])||texts[q].length>12)digits++;q++;}
  if(q-i>=6&&digits*2>=q-i){for(k=i;k<q;k++)mark[k]=k===i?'cells':'cell';}
  if(q>i)i=q-1;
 }
 // 4. Sentences cut in two, also across a printed page's header.
 for(i=0;i<n;i++){
  if(!texts[i]||mark[i]&&mark[i]!=='join'&&mark[i]!=='tight')continue;
  for(j=i+1;j<n&&mark[j]==='page';)j++;
  if(j>=n||!texts[j]||mark[j]||!cut(texts[i],texts[j]))continue;
  if(!mark[i])mark[i]='first';
  for(k=i+1;k<j;k++)mark[k]='gap';
  mark[j]=/\p{L}[\u2010\u00ad-]$/u.test(texts[i])&&/^\p{Ll}/u.test(texts[j])?'tight':'join';
 }
 return mark;
}
// end of flow
/**
 * Whether this WebView can give nodes to a slot one by one; the first ones took a list. A shadow tree cannot be
 * taken off again, so this is asked before any chapter gets one.
 */
function slots(){
 try{
  var host=document.createElement('div'),slot=document.createElement('slot');host.append('x');
  host.attachShadow({mode:'open',slotAssignment:'manual'}).append(slot);slot.assign(host.firstChild);
  return slot.assignedNodes().length===1;
 }catch(e){return false;}
}
/** Elements and text; a slot refuses comments. */
function shown(node){return node.nodeType===1||node.nodeType===3||node.nodeType===4;}
/**
 * Draws each group inside a block of its own. The blocks live in a shadow tree, so the chapter's own tree, the
 * saved positions and the highlights stay as they are. Without them the groups would be bare lines between
 * blocks, where Chrome loses a selection that is being dragged and its menu.
 */
function box(host,ends){
 var root=host.attachShadow({mode:'open',slotAssignment:'manual'}),run=[],last=null;
 function put(group){
  var slot=document.createElement('slot'),block=null;
  if(group){block=document.createElement('div');block.style.margin='var(--wb-gap,0) 0';block.append(slot);}
  root.append(block||slot);slot.assign.apply(slot,run);run=[];return slot;
 }
 Array.prototype.forEach.call(host.childNodes,function(node){
  if(ends.has(node)){put(false);last=ends.get(node);}
  // Line breaks of the file between two pieces would show as spaces.
  if(!shown(node)||last&&node.nodeType===3&&!node.data.trim())return;
  run.push(node);
  if(node===last){put(true);last=null;}
 });
 var tail=put(false);
 // Highlights are drawn in elements that Readium adds later; a node without a slot is not shown.
 new MutationObserver(function(changes){changes.forEach(function(c){c.addedNodes.forEach(function(node){
  if(node.parentNode===host&&shown(node)&&!node.assignedSlot)tail.assign.apply(tail,tail.assignedNodes().concat(node));
 });});}).observe(host,{childList:true});
}
function apply(){
 var source=document.querySelector('meta[name=generator]');
 if(!source||!/^pdftohtml/i.test(source.content)||!slots())return;
 var HOSTS=/^(?:article|aside|blockquote|body|div|footer|header|main|nav|section)$/;
 var all=Array.prototype.slice.call(document.querySelectorAll('p')),texts=[],nodes=[],last=null;
 if(all.length>6000)return;
 all.forEach(function(p){
  if(last&&p.previousElementSibling!==last){texts.push(null);nodes.push(null);}
  var plain=HOSTS.test(p.parentElement.localName)&&!p.parentElement.shadowRoot&&!p.closest('table,li')&&!p.hasAttribute('data-wb-head')&&!p.hasAttribute('data-wb-align')&&!p.querySelector('img,svg');
  texts.push(plain?p.textContent.replace(/\s+/g,' ').trim():null);nodes.push(p);last=p;
 });
 var OPENS={first:1,start:1,cells:1},open=null,hosts=new Map();
 flow(texts).forEach(function(m,i){
  if(!m||m==='line')return;
  var p=nodes[i],host=p.parentElement;p.setAttribute('data-wb-flow',m);
  if(!hosts.has(host))hosts.set(host,new Map());
  if(m==='page'||m==='gap')return;
  if(OPENS[m])open=p;
  hosts.get(host).set(open,p);
 });
 hosts.forEach(function(ends,host){
  host.setAttribute('data-wb-flows','');
  ends.forEach(function(p){p.setAttribute('data-wb-end','');});
  if(ends.size)box(host,ends);
 });
}
document.addEventListener('DOMContentLoaded',function(){try{apply();}catch(e){}});
})();
""".trimIndent()

/** Effects of the marks set by [convertedPdfScript]; [clean] is the selector of clean layout. */
internal fun convertedPdfCss(clean: String): String {
    val strong = "$clean[style*=readium-advanced-on]"
    fun mark(vararg names: String) = names.joinToString(",") { "$strong p[data-wb-flow=$it]" }
    fun inside(vararg names: String) = names.joinToString(",") { "$strong p[data-wb-flow=$it]:not([data-wb-end])" }
    fun opening(vararg names: String) = names.joinToString(",") { "$strong p[data-wb-flow=$it]::before" }
    // Lines made of inline paragraphs take their alignment from the parent, and their space from the block around them.
    return "$strong [data-wb-flows]{--wb-gap:var(--USER__paraSpacing,1em);text-align:var(--USER__textAlign,justify)!important}" +
        "$strong p[data-wb-flow]{display:inline!important}" +
        "${opening("join", "on", "cell")}{content:\" \"}" +
        // Between the pieces of a group only, so that every line starts at the edge.
        "${inside("start", "on")}{margin-inline-end:.5em!important}" +
        "${inside("cells", "cell")}{margin-inline-end:.9em!important}" +
        // Printed page headers leave the flow, so that margins and words around them close up; links to them still work.
        "${mark("page", "gap")}{display:block!important;position:absolute;height:0;overflow:hidden;font-size:0!important;line-height:0!important;user-select:none}"
}
