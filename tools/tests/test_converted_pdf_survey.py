import importlib.util, json, subprocess, tempfile, unittest, zipfile
from pathlib import Path

PATH = Path(__file__).parents[1] / "converted-pdf/survey.py"
spec = importlib.util.spec_from_file_location("survey", PATH)
survey = importlib.util.module_from_spec(spec)
spec.loader.exec_module(survey)
CUT = "<p>When the model is trained, the first set of data may only contain some</p>\n<p>fraudulent claims.</p>"


def epub(path, body, made=True):
    path.parent.mkdir(parents=True, exist_ok=True)
    meta = '<meta name="generator" content="pdftohtml 0.36"/>' if made else ""
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("a.html", f"<html><head>{meta}</head><body>{body}</body></html>")


class SurveyTest(unittest.TestCase):
    def test_paragraphs_break_at_other_blocks_and_pictures(self):
        self.assertEqual(survey.paragraphs("<p>a &amp; b</p><p>c</p><h2>t</h2><p><img src='x'/></p><p>d</p>"), ["a & b", "c", None, None, "d"])

    def test_sorts_links_once_per_book_and_leaves_the_library_alone(self):
        with tempfile.TemporaryDirectory() as tmp:
            library, out = Path(tmp, "library"), Path(tmp, "out")
            epub(library / "x/one.epub", CUT)
            (library / "en").mkdir()
            (library / "en/one.epub").write_bytes((library / "x/one.epub").read_bytes())
            (library / "x/one.pdf").write_bytes(b"%PDF")
            epub(library / "x/fine.epub", CUT, made=False)
            before = sorted((str(p), p.stat().st_mtime_ns) for p in library.rglob("*"))
            for _ in range(2):
                run = subprocess.run(["python3", PATH, library, out], capture_output=True, text=True)
                self.assertEqual(run.returncode, 0, run.stderr)
            links = [p for p in out.rglob("*.epub")]
            self.assertEqual([(p.parent.name, p.resolve()) for p in links], [(survey.HEAVY, (library / "x/one.epub").resolve())])
            self.assertIn("one.pdf", (out / "books.csv").read_text())
            self.assertEqual(before, sorted((str(p), p.stat().st_mtime_ns) for p in library.rglob("*")))

    def test_refuses_the_library_and_folders_it_did_not_make(self):
        with tempfile.TemporaryDirectory() as tmp:
            epub(Path(tmp, "library/one.epub"), CUT)
            Path(tmp, "mine").mkdir()
            Path(tmp, "mine/keep").touch()
            for out in ("library/out", "mine"):
                self.assertNotEqual(subprocess.run(["python3", PATH, Path(tmp, "library"), Path(tmp, out)], capture_output=True).returncode, 0)


if __name__ == "__main__":
    unittest.main()
