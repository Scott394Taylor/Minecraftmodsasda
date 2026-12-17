"""Shared fixtures for the harness tests. Tests must not depend on the session that runs them."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))


@pytest.fixture(autouse=True)
def _not_a_cloud_project_thread(monkeypatch):
    """A cloud project thread sets these; the harness then reports the guard hook as not run. Clear them so tests
    see the default (hooks run) unless a test sets them itself."""
    monkeypatch.delenv("CLAUDE_CODE_PROJECTS_SESSION", raising=False)
    monkeypatch.delenv("CLAUDE_CODE_ENTRYPOINT", raising=False)
