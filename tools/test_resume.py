"""Exercise the Hub resume guard on a local page using Python Playwright and Chromium."""

import shutil
from pathlib import Path

from playwright.sync_api import sync_playwright


BRIDGE = Path(__file__).resolve().parents[1] / "app/src/main/resources/agy_js/agent_bridge.js"
PAGE = """<html><body>
<button aria-label="Stop generating">Stop</button>
<p id="answer">Hello</p><textarea></textarea>
<div id="composer" role="textbox" contenteditable="true"></div>
</body></html>"""


def test_resume_guard():
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=shutil.which("chromium"))
        for case in ("stalled", "text stream", "child stream", "focused", "blurred", "editable"):
            page = browser.new_page()
            loads = []

            def serve(route):
                if route.request.is_navigation_request():
                    loads.append(route.request.url)
                route.fulfill(content_type="text/html", body=PAGE)

            page.route("https://example.test/**", serve)
            page.clock.install()
            page.goto("https://example.test/")
            page.evaluate(BRIDGE.read_text())
            page.clock.run_for(2500)
            page.evaluate("""scenario => {
                const draft = document.querySelector('textarea');
                if (scenario === 'focused' || scenario === 'blurred') {
                    draft.value = 'unsent';
                    draft.focus();
                    if (scenario === 'blurred') draft.blur();
                }
                if (scenario === 'editable') {
                    document.querySelector('#composer').textContent = 'unsent';
                }
            }""", case)
            page.clock.run_for(100)
            page.evaluate("window.__agyNotifyHostResume(5000)")
            page.clock.run_for(1500)
            if case == "text stream":
                page.evaluate("document.querySelector('#answer').firstChild.appendData(' there')")
            if case == "child stream":
                page.evaluate("document.querySelector('#answer').append(' there')")
            page.clock.run_for(2100)
            if case == "stalled":
                page.wait_for_function("!window.__agyNotifBridgeInstalled", timeout=3000)
            assert len(loads) == (2 if case == "stalled" else 1), (case, loads)
            if "stream" in case:
                assert page.locator("#answer").text_content() == "Hello there"
            if case in ("focused", "blurred"):
                assert page.locator("textarea").input_value() == "unsent"
            if case == "editable":
                assert page.locator("#composer").text_content() == "unsent"
            print("PASS", case)
            page.close()
        browser.close()


if __name__ == "__main__":
    test_resume_guard()
