package dev.kent.windbook.reader

/**
 * Runs in every EPUB chapter and marks what the book sets apart on purpose, so clean layout can keep it:
 * short centred or right-aligned paragraphs, titles written as larger paragraphs, tight letter spacing,
 * and tables too wide for the column. Long text that inherits centring from a wrapper is marked as body text,
 * which Readium's own rule does not reach. It measures the book's own styles by hiding Readium's clean-layout
 * flag for the duration of one synchronous read.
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
function most(o){return Object.keys(o).sort(function(a,b){return o[b]-o[a];})[0];}
function mark(){
 var saved=root.getAttribute('style');
 if(!saved||saved.indexOf('readium')===-1)return;
 var blocks=all('p,div').filter(function(e){return e.localName==='p'||!e.querySelector('p,div,table,ul,ol,dl,pre,blockquote,section,h1,h2,h3,h4,h5,h6');});
 var runs=all('p,div,li,span');
 if(blocks.length>LIMIT||runs.length>LIMIT*3)return;
 performance.mark('wb-layout-start');
 var aligns={},sizes={},rows=[],tight=[];
 root.setAttribute('style',saved.replace(/readium-advanced-on/g,'wb-measure'));
 try{
  blocks.forEach(function(e){
   var s=getComputedStyle(e),t=clean(e.textContent),n=t.length,own=parseFloat(s.fontSize),size=own,kids=e.children;
   while(n&&kids.length===1&&clean(kids[0].textContent)===t){size=Math.max(size,parseFloat(getComputedStyle(kids[0]).fontSize));kids=kids[0].children;}
   var a=s.textAlign.replace('-webkit-','');
   if(a==='end'&&s.direction==='ltr')a='right';
   if(a==='right'&&s.direction==='rtl')a='start';
   if(n){aligns[a]=(aligns[a]||0)+n;var k=Math.round(size*2)/2;sizes[k]=(sizes[k]||0)+n;}
   rows.push({e:e,a:a,n:n,own:own,size:size,image:!n&&!!e.querySelector('img,svg')});
  });
  runs.forEach(function(e){if(parseFloat(getComputedStyle(e).letterSpacing)<-0.2)tight.push(e);});
 }finally{root.setAttribute('style',saved);}
 var bodyAlign=most(aligns),bodySize=parseFloat(most(sizes))||16;
 rows.forEach(function(r){
  var cell=!!r.e.closest('table');
  if(r.a==='center'||r.a==='right'){
   if(r.image||r.n&&r.n<=(r.a===bodyAlign?80:300))r.e.setAttribute('data-wb-align',r.a);
   else if(r.n&&!cell)r.e.setAttribute('data-wb-align','body');
  }
  if(!r.n||r.n>160||r.size/bodySize<1.15||cell)return;
  var ratio=r.own/bodySize,step=0;
  if(ratio>=1.15)STEPS.forEach(function(v,i){if(!step||Math.abs(v-ratio)<Math.abs(STEPS[step-1]-ratio))step=i+1;});
  r.e.setAttribute('data-wb-head',step);
 });
 tight.forEach(function(e){e.setAttribute('data-wb-tight','');});
 performance.measure('wb-layout','wb-layout-start');
}
function fits(t){
 var box=t.parentElement;while(box.parentElement&&!box.clientWidth)box=box.parentElement;
 var s=getComputedStyle(box);
 return t.scrollWidth<=box.clientWidth-parseFloat(s.paddingLeft)-parseFloat(s.paddingRight)+1;
}
function tables(){
 queued=false;
 var list=all('table');if(!list.length||list.length>500)return;
 var page=document.scrollingElement,x=page.scrollLeft,y=page.scrollTop;
 list.forEach(function(t){t.removeAttribute('data-wb-table');});
 list.filter(function(t){return !fits(t);}).forEach(function(t){t.setAttribute('data-wb-table','wide');});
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
