package dev.kent.windbook.reader

/**
 * Runs in every EPUB chapter and marks what the book sets apart on purpose, so clean layout can keep it:
 * short centred or right-aligned paragraphs, titles written as larger paragraphs, tight letter spacing,
 * and tables too wide for the column. It measures the book's own styles by hiding Readium's clean-layout
 * flag and the reader's font size for the duration of one synchronous read.
 *
 * Body size and body alignment come from the chapter's long paragraphs, so many short lines (code, dialogue,
 * notes) cannot pass for the running text. Where the running text itself is centred, only titles, images and
 * lines without letters (`* * *`) stay centred; the rest is marked `body`, including text that inherits
 * centring from a wrapper, which Readium's own rule does not reach.
 *
 * It only adds or removes `data-wb-*` attributes: nodes and text stay as they are, so locators and
 * highlights keep working. The marks have no effect until [layoutCss] applies them in clean layout.
 * Tables are measured after `load`, when Readium has set the final page width, and again whenever the
 * reader's settings or the window size change.
 *
 * The text must not contain a closing tag, the end of a CDATA section, or the opening html, head or body
 * tags: chapters are XHTML and Readium searches the served page for those strings.
 */
internal fun layoutScript(): String = """
(function(){
var LIMIT=6000,STEPS=[1.15,1.3,1.45,1.6,1.75],root=document.documentElement,queued=false;
function all(s){return Array.prototype.slice.call(document.querySelectorAll(s));}
function clean(t){return t.replace(/\s+/g,' ').trim();}
function add(o,k,n){o[k]=(o[k]||0)+n;}
function side(a){return a==='center'||a==='right';}
function most(o){return Object.keys(o).sort(function(a,b){return o[b]-o[a];})[0];}
function longestLine(e,n){
 if(!e.querySelector('br'))return n;
 return Math.max.apply(null,e.innerHTML.split(/<br\b[^>]*>/i).map(function(h){return clean(h.replace(/<[^>]*>/g,'')).length;}));
}
function mark(){
 var saved=root.getAttribute('style');
 if(!saved||saved.indexOf('readium')===-1)return;
 var blocks=all('p,div').filter(function(e){return e.localName==='p'||!e.querySelector('p,div,table,ul,ol,dl,pre,blockquote,section,h1,h2,h3,h4,h5,h6');});
 var runs=all('p,div,li,span');
 if(blocks.length>LIMIT||runs.length>LIMIT*3)return;
 performance.mark('wb-layout-start');
 var aligns={},sizes={},anySizes={},long=0,rows=[],tight=[];
 root.setAttribute('style',saved.replace(/readium-advanced-on/g,'wb-measure').replace(/--USER__fontSize/g,'--wb-size'));
 try{
  blocks.forEach(function(e){
   var s=getComputedStyle(e),t=clean(e.textContent),n=t.length,own=parseFloat(s.fontSize),size=own,kids=e.children;
   while(n&&kids.length===1&&clean(kids[0].textContent)===t){size=Math.max(size,parseFloat(getComputedStyle(kids[0]).fontSize));kids=kids[0].children;}
   var a=s.textAlign.replace('-webkit-','');
   if(a==='end'&&s.direction==='ltr')a='right';
   if(a==='right'&&s.direction==='rtl')a='start';
   var line=longestLine(e,n),cell=!!e.closest('table'),k=Math.round(size*2)/2;
   if(n&&!cell){
    add(anySizes,k,n);
    if(line>160){long+=n;add(aligns,a,n);add(sizes,k,n);}
   }
   rows.push({e:e,a:a,n:n,line:line,own:own,size:size,cell:cell,letters:/\p{L}/u.test(t),image:!n&&!!e.querySelector('img,svg'),
    wrapped:e.localName==='p'&&side(getComputedStyle(e.parentElement).textAlign.replace('-webkit-',''))});
  });
  runs.forEach(function(e){if(parseFloat(getComputedStyle(e).letterSpacing)<-0.2)tight.push(e);});
 }finally{root.setAttribute('style',saved);}
 var big=Object.keys(sizes).filter(function(k){return sizes[k]>=long/10;}).map(parseFloat);
 var bodySize=big.length?Math.max.apply(null,big):parseFloat(most(anySizes))||16,bodyAlign=long>1000?most(aligns):'';
 rows.forEach(function(r){
  var head=r.n&&r.n<=160&&!r.cell&&r.size/bodySize>=1.15;
  if(side(r.a)&&(r.image||r.n&&r.line<=300&&(r.a!==bodyAlign||r.cell||head||!r.letters)))r.e.setAttribute('data-wb-align',r.a);
  else if(r.n&&!r.cell&&!head&&(side(r.a)||r.wrapped))r.e.setAttribute('data-wb-align','body');
  if(!head)return;
  var ratio=r.own/bodySize,step=0;
  if(ratio>=1.15)STEPS.forEach(function(v,i){if(!step||Math.abs(v-ratio)<Math.abs(STEPS[step-1]-ratio))step=i+1;});
  r.e.setAttribute('data-wb-head',step);
 });
 tight.forEach(function(e){e.setAttribute('data-wb-tight','');});
 performance.measure('wb-layout','wb-layout-start');
}
function fits(t){
 var box=t.parentElement;while(box.parentElement&&!box.clientWidth)box=box.parentElement;
 var s=getComputedStyle(box),own=getComputedStyle(t);
 // An overflowing table reports a negative margin that would hide the overflow.
 return t.scrollWidth+Math.max(0,parseFloat(own.marginLeft))+Math.max(0,parseFloat(own.marginRight))<=box.clientWidth-parseFloat(s.paddingLeft)-parseFloat(s.paddingRight)+1;
}
function tables(){
 queued=false;
 var list=all('table');if(!list.length||list.length>500)return;
 var page=document.scrollingElement,x=page.scrollLeft,y=page.scrollTop;
 all('[data-wb-cell]').forEach(function(c){c.removeAttribute('data-wb-cell');});
 list.forEach(function(t){t.removeAttribute('data-wb-table');});
 var small=parseFloat(getComputedStyle(root).fontSize)*.85+.1;
 list.filter(function(t){return !fits(t);}).forEach(function(t){
  t.setAttribute('data-wb-table','wide');
  Array.prototype.forEach.call(t.querySelectorAll('td,th'),function(c){if(parseFloat(getComputedStyle(c).fontSize)>small)c.setAttribute('data-wb-cell','');});
 });
 if(page.scrollLeft!==x)page.scrollLeft=x;
 if(page.scrollTop!==y)page.scrollTop=y;
}
function later(){if(!queued){queued=true;requestAnimationFrame(tables);}}
document.addEventListener('DOMContentLoaded',function(){try{mark();}catch(e){}});
window.addEventListener('load',function(){
 try{tables();}catch(e){}
 new MutationObserver(later).observe(root,{attributes:true,attributeFilter:['style']});
 window.addEventListener('resize',later);
});
})();
""".trimIndent()
