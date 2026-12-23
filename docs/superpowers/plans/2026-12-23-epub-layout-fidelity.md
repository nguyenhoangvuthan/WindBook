# EPUB Layout Fidelity Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Clean layout keeps the titles, alignment, centred images and whole table words of an EPUB, and shows images whose file name differs only in case.

**Architecture:** A script injected next to the `wb-layout` style measures each chapter's own styles at `DOMContentLoaded` and adds `data-wb-*` attributes; CSS behind Readium's `readium-advanced-on` selector gives them effect. Tables are measured at `load` and again when the root style or the window size changes. A small container wrapper retries image lookups ignoring case.

**Tech Stack:** Kotlin, Readium 3.4.0, WebView JavaScript and CSS, Robolectric, AndroidX Test.

**Spec:** `docs/superpowers/specs/2026-12-23-epub-layout-fidelity-design.md` (approved by the owner on 2026-12-23)

## Global Constraints

- Branch `epub-layout-fidelity`. No push, no tags, no AI attribution in commits.
- No new Gradle dependency, no database change, no new setting, no new user-visible string.
- Book files are never changed. `/home/kent/Library` is read-only. Book titles, paths and page screenshots stay out of git.
- "Keep original formatting" must look exactly as in 0.1.18: every new CSS rule starts with `:root[style*=readium-advanced-on]`.
- The script adds and removes `data-wb-*` attributes only. It never adds, moves or removes nodes or text, and never sets an inline style on book elements.
- Thresholds: alignment at most 300 characters (80 when it is also the body alignment); heading at most 160 characters and at least 1.15× body size, shown at no more than 1.75×; detection at most 150 ms for a typical chapter on the emulator.
- CI before each code commit: `./gradlew :core:model:test :core:data:testDebugUnitTest :reader:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug`. Baseline: 778 tests, 0 failures; lint 0 errors, 26 warnings.
- Device tests: `./gradlew :reader:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.kent.windbook.reader.<Class>` on AVD `Medium_Phone_API_37.0`.

## Facts the tasks rely on

- Readium writes the reader settings into `<html style="…">` before serving a chapter, and inserts `ReadiumCSS-after.css` and its page script before the first `</head>`, after our injection. Its script tag follows the stylesheets, so `DOMContentLoaded` fires with every stylesheet applied. Fixed-layout books get no such root style.
- The injected text must not contain `</`, `]]>`, `<html`, `<head` or `<body`: Readium looks for those strings in the served page, and chapters are XHTML. The script is wrapped in `//<![CDATA[` … `//]]>`.
- Readium's alignment rule has specificity (0,3,3). Ours repeats the root attribute selector, giving (0,4,0).
- `readium.findFirstVisibleLocator()` builds CSS selectors from any attribute, so without Task 2 a saved position could contain `[data-wb-align='center']`.
- The page width is final only after `load`, when Readium sets `--RS__viewportWidth` on the root style.

## Review Focus

1. Chapter opened with "Keep original formatting", then switched to clean layout without a reload: titles must be centred at once (Task 1).
2. Position saved while a marked title is at the top of the page: the saved selector must not mention `data-wb-` (Task 2).
3. Font size raised after opening, so a table that fitted no longer does: it must switch to breaking, not spill (Task 3).
4. Very long chapter, or a script error: the page stays readable and unmarked, and the root style is restored (Task 1).
5. Two image files that differ only in case: neither is guessed (Task 4).

## Files

| File | Change |
|---|---|
| `reader/src/main/kotlin/dev/kent/windbook/reader/LayoutScript.kt` | Create: `layoutScript()` |
| `reader/src/main/kotlin/dev/kent/windbook/reader/LayoutCss.kt` | New rules; inject the script after the style |
| `reader/src/main/kotlin/dev/kent/windbook/reader/ReaderNavigationTarget.kt` | Selector without marks in `visibleReadingLocatorScript` |
| `reader/src/main/kotlin/dev/kent/windbook/reader/CaseInsensitiveImages.kt` | Create: container wrapper |
| `reader/src/main/kotlin/dev/kent/windbook/reader/ReadiumServices.kt` | Wire the wrapper |
| `reader/src/androidTest/kotlin/dev/kent/windbook/reader/LayoutPage.kt` | Create: shared device fixture |
| `reader/src/androidTest/kotlin/dev/kent/windbook/reader/LayoutFidelityDeviceTest.kt` | Create: Tasks 1–4 on a real WebView |
| `reader/src/androidTest/kotlin/dev/kent/windbook/reader/RealBooksLayoutDeviceTest.kt` | Create: opt-in measurement of pushed books (Task 5) |
| `reader/src/test/kotlin/dev/kent/windbook/reader/LayoutCssTest.kt`, `CaseInsensitiveImagesTest.kt`, `ReadiumEngineTest.kt` | JVM tests |

---

### Task 1: Mark titles, alignment, images and tight text

**Files:** Create `LayoutScript.kt`, `LayoutPage.kt`, `LayoutFidelityDeviceTest.kt`. Modify `LayoutCss.kt`, `LayoutCssTest.kt`.

**Interfaces:**
- Produces: `internal fun layoutScript(): String` (JavaScript without the tag). Attributes `data-wb-align="center|right"`, `data-wb-head="0".."5"`, `data-wb-tight=""`, `data-wb-table="wide"`. `performance.getEntriesByName('wb-layout')[0].duration` is the detection time.
- Produces (androidTest): `class LayoutPage(css: String, body: String, typography: ReaderTypography = ReaderTypography(), images: Map<String, ByteArray> = emptyMap()) : AutoCloseable` with `fun eval(script: String): String` (outer quotes removed), `fun apply(typography: ReaderTypography)` (waits 500 ms) and `fun recordedLocator(): String`. It builds a one-chapter EPUB with `s.css` like `ReaderLayoutDeviceTest`, binds `ReaderHostFragment`, and waits for the first locator plus 1500 ms.

- [ ] **Step 1: Write the failing JVM tests** in `LayoutCssTest`

```kotlin
@Test fun injectsTheScriptOnceInsideTheHeadAndKeepsXhtmlWellFormed() {
    val out = inject("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>t</title></head><body><p>x</p></body></html>")
    assertEquals(1, Regex("<script id=\"wb-layout-script\">").findAll(out).count())
    assertTrue(out.indexOf("wb-layout-script") < out.indexOf("</head>"))
    javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(out.byteInputStream())
}

@Test fun theScriptHoldsNoTextReadiumOrXhtmlWouldMisread() {
    listOf("</", "]]>", "<html", "<head", "<body").forEach { assertFalse(it, layoutScript().contains(it)) }
}

@Test fun everyMarkRuleOnlyAppliesInCleanLayout() {
    layoutCss().split('}').filter { it.contains("data-wb-") }.also { assertTrue(it.isNotEmpty()) }
        .flatMap { it.substringBefore('{').split(',') }
        .forEach { assertTrue(it, it.startsWith(":root[style*=readium-advanced-on]")) }
}
```

- [ ] **Step 2: Write the failing device tests** in `LayoutFidelityDeviceTest`. Fixture: body text is 30 `<p id="bN">` of about 200 characters. `align(id)`, `size(id)` and `rem()` read `getComputedStyle`.

| Test | Page | Assertions |
|---|---|---|
| `keepsStyledTitlesAndAlignment` | `.t{text-align:center;font-size:1.5em}.c{text-align:center}.r{text-align:right}` on `#t`, `#c`, `#r`; `#inner` = `<p><span style="font-size:1.4em">Title</span></p>` | `t` centre, size between 1.4 and 1.5 rem; `c` centre and 1 rem; `r` right; `inner` has `data-wb-head="0"`; `b1` justify, 1 rem, no `data-wb-*` |
| `capsHugeTitlesAndFollowsTheReadersSize` | title `font-size:4em`; then `apply(ReaderTypography(size=150))` | 1.75 rem before and after; `rem()` grows by 1.5 |
| `chapterCentredThroughoutIsStillJustified` | `body{text-align:center}`, one 40-character `#s` | `b1` justify; `s` centre |
| `keepsCentredImageParagraphs` | `.c` paragraph holding only `<img src="a.png"/>` | centre |
| `resetsTightLetterSpacing` | `.k{letter-spacing:-1px}` | `normal` |
| `cellTextIsNotAHeading` | `td p{font-size:1.5em}` | no `data-wb-head` |
| `originalFormattingIsUntouchedAndSwitchesWithoutReload` | open with `ReaderTypography(originalLayout=true)`, title 4em; then `apply(ReaderTypography())` | first 4 × `rem()`; after the switch 1.75 × `rem()` and centre |
| `marksChangeNoText` | any | `document.body.textContent` equals the source text; no book element has a `style` attribute |
| `chapterOverTheLimitStaysPlain` | 6001 `<p>` | no `data-wb-` attributes; root style contains `readium-advanced-on` and not `wb-measure` |

- [ ] **Step 3: Run both sets.** Expected: JVM fails to compile (`layoutScript` missing). With a stub returning `""`, the device tests fail on the first `align("t")`, while `originalFormatting…` passes its first half.

- [ ] **Step 4: Create `LayoutScript.kt`** with this script in a raw string (escape `$` if any is added). It was tried on a synthetic page in desktop Firefox; WebView is proved by Step 6.

```js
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
  if((r.a==='center'||r.a==='right')&&(r.image||r.n&&r.n<=(r.a===bodyAlign?80:300)))r.e.setAttribute('data-wb-align',r.a);
  if(!r.n||r.n>160||r.size/bodySize<1.15||r.e.closest('table'))return;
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
```

- [ ] **Step 5: Extend `layoutCss()`** with `val strong = ":root[style*=readium-advanced-on][style*=readium-advanced-on]"` and inject `<script id="wb-layout-script">//<![CDATA[\n…\n//]]></script>` straight after the style. Rules, in this order:

```css
S [data-wb-head]{text-align:start!important;margin-top:1em!important;margin-bottom:.5em!important;line-height:1.3!important;hyphens:none!important;break-after:avoid;break-inside:avoid}
S [data-wb-head]+[data-wb-head]{margin-top:0!important}
S [data-wb-head="1"]{font-size:1.15rem!important}  /* 2: 1.3rem, 3: 1.45rem, 4: 1.6rem, 5: 1.75rem */
S [data-wb-align=center]{text-align:center!important}
S [data-wb-align=right]{text-align:right!important}
S [data-wb-tight]{letter-spacing:normal!important}
```

- [ ] **Step 6: Run** `LayoutCssTest`, `LayoutFidelityDeviceTest`, `ReaderLayoutDeviceTest`. Expected: PASS.
- [ ] **Step 7: Run CI and commit** `feat(reader): keep styled titles and alignment in clean layout`.

### Task 2: Saved positions never mention the marks

**Files:** Modify `ReaderNavigationTarget.kt` (`visibleReadingLocatorScript`). Test in `LayoutFidelityDeviceTest`.

- [ ] **Step 1: Write the failing test** `savedPositionOnAMarkedTitleUsesNoMark`: the page starts with two centred 1.5em `<p>` without id or class (`body>p:nth-of-type(-n+2)` in `s.css`). Assert `recordedLocator()` does not contain `data-wb-`, that its `cssSelector` matches exactly one element, and that `eval(navigationVisibilityScript(locator)!!)` is `true`.
- [ ] **Step 2: Run it.** Expected: FAIL, the selector contains `data-wb-`. If Readium happens to pick another selector for this page, change the fixture until the failure shows.
- [ ] **Step 3: Implement.** In the script, once `root` is resolved, when `loc.locations.cssSelector` contains `data-wb-`, replace it with the `:nth-child` path from `:root` (`:root > :nth-child(2) > :nth-child(5)`), the form Readium itself falls back to.
- [ ] **Step 4: Run** the test plus `ReaderRestoreDeviceTest`, `ReaderNavigationQuoteDeviceTest`, `EpubSelectionDeviceTest`. Expected: PASS (`EpubSelectionDeviceTest` flakes on the base too; rerun once).
- [ ] **Step 5: Commit** `fix(reader): keep layout marks out of saved positions`.

### Task 3: Whole words in tables

**Files:** Modify `LayoutCss.kt`. Tests in `LayoutCssTest`, `LayoutFidelityDeviceTest`.

- [ ] **Step 1: Write the failing device tests.** A word is whole when a `Range` over it has one client rect.
  - `tableThatFitsKeepsWordsWhole`: three columns, the first `width:5%` holding "Responsibility". Whole; no `data-wb-table`.
  - `tooWideTableBreaksInsteadOfSpilling`: eight columns of "Internationalization". Marked `wide`; its right edge is at most the text column's right edge + 1; cell size is 0.85 rem.
  - `tableIsMeasuredAgainWhenTheTextGrows`: a table that fits at 100 %; `apply(ReaderTypography(size=200))` marks it and it stays inside the column; back at 100 the mark is gone.
  - `longTableOverSeveralPagesIsNotMistakenForWide`: 80 short rows. No mark.
  - `originalFormattingKeepsTodaysTableWrapping`: computed `overflow-wrap` in a cell is `anywhere`.
- [ ] **Step 2: Run.** Expected: the first and third fail because the word is split; the last passes.
- [ ] **Step 3: Implement** the rules (C = one root selector):

```css
C td,C th,C td *,C th *{overflow-wrap:break-word!important;hyphens:manual!important}
C table[data-wb-table] td,C table[data-wb-table] th,C table[data-wb-table] td *,C table[data-wb-table] th *{overflow-wrap:anywhere!important;hyphens:auto!important}
C table[data-wb-table] td,C table[data-wb-table] th,C table[data-wb-table] td :is(p,div,li),C table[data-wb-table] th :is(p,div,li){font-size:.85rem!important}
```

- [ ] **Step 4: Run** `LayoutCssTest`, `LayoutFidelityDeviceTest`, `ReaderLayoutDeviceTest`. Expected: PASS.
- [ ] **Step 5: Run CI and commit** `feat(reader): keep table words whole when the table fits`.

### Task 4: Images whose name differs only in case

**Files:** Create `CaseInsensitiveImages.kt`, `CaseInsensitiveImagesTest.kt`. Modify `ReadiumServices.kt`, `ReadiumEngineTest.kt`.

**Interfaces:** Produces `internal class CaseInsensitiveImages(private val inner: Container<Resource>) : Container<Resource> by inner` overriding `get(url: Url): Resource?`.

- [ ] **Step 1: Write the failing tests** with a map-backed `Container<Resource>`:
  - `exactNameWins`: `a.png` and `A.png` both exist; each returns its own bytes.
  - `singleCaseVariantIsServed`: only `Images/Pic.JPG` exists; `images/pic.jpg` returns it. The same for a name with Vietnamese letters and a space.
  - `ambiguousVariantsAreNotGuessed`: `Pic.jpg` and `PIC.jpg` exist; `pic.jpg` returns null.
  - `onlyImagesAreRetried`: `C1.xhtml` exists; `c1.xhtml` returns null.
  - In `ReadiumEngineTest`, `openedEpubServesAnImageWhoseNameDiffersInCase` through `session.publication.get`.
- [ ] **Step 2: Run.** Expected: compile failure, then null for the variants.
- [ ] **Step 3: Implement.** On a null exact result, for `png jpg jpeg gif svg webp`, look up a lazily built `Map<String, Url?>` keyed by the decoded path in `Locale.ROOT` lower case, null when several entries share a key. Wire: `container = TransformingContainer(CaseInsensitiveImages(container), ::wrapHtmlWithLayoutCss)`.
- [ ] **Step 4: Run** `:reader:testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Run CI and commit** `fix(reader): show images whose name differs only in case`.

### Task 5: Real books, review and test build

**Files:** Create `RealBooksLayoutDeviceTest.kt`, `docs/testing/epub-layout-fidelity-checklist.md`. Modify `app/build.gradle.kts` (versionCode 20, versionName 0.1.19), `AGENTS.md`, the roadmap.

- [ ] **Step 1: Write the opt-in test.** Skipped by `assumeTrue` unless the runner argument `wbBooks` names a folder on the device holding `<n>.epub` and `<n>.href`. For each book it opens that chapter, records detection time, the count of each mark and whether anything is wider than the column, and saves a screenshot to the app's external files folder. It prints numbers only, never titles.
- [ ] **Step 2: Copy the 12 prototype books** (chosen by `.superpowers/research/epub-layout/spike.py`) to the emulator and run it. Gate: every chapter at most 150 ms, no spill. Compare the screenshots with 0.1.18. If a limit or threshold must change, change it test-first and record it in the checklist.
- [ ] **Step 3: Run the whole `:reader` device suite and CI.** Expected: all pass, 0 lint errors, no new kind of lint warning.
- [ ] **Step 4: Independent whole-branch review,** then one fix pass; every Critical or Important fix gets a failing test first.
- [ ] **Step 5: Build 0.1.19 (code 20),** install it on the emulator, reopen a book saved by 0.1.18 and confirm the position holds. Export `Updraft-0.1.19-epub-layout-debug.apk` and its `.sha256` to `publish/` (untracked). State in the hand-off that this machine's debug key differs from the phone's.
- [ ] **Step 6: Remove copied books and app data** from the emulator, update `AGENTS.md` §8–9, the roadmap and the checklist, and commit `docs: record EPUB layout fidelity 0.1.19`. Merging and pushing stay with the owner.
