"""Validate the contract and compare Python and Babashka on the same tracks."""

import dataclasses
import json
import os
import shutil
import subprocess
from pathlib import Path
from runpy import run_path

import pytest
from blockether.vis import _extension_bindings
from jsonschema import Draft202012Validator
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

from vis_music.engine import webaudio
from vis_music.tools import MusicTools

ROOT = Path(__file__).resolve().parents[1]
CONTRACT = json.loads((ROOT / "vis-extension.json").read_text())


def package_result(result):
    """Give the result validator the package definitions."""
    return {**result, "$defs": CONTRACT["$defs"]}


FIXTURE = json.loads((ROOT / "tests/fixtures/music-parity.json").read_text())
TOOLS = {t["id"]: t for t in CONTRACT["groups"][0]["methods"]}


def test_python_entry_binds_declared_tools(monkeypatch, tmp_path):
    cache = tmp_path / "music-cache"
    monkeypatch.setenv("VIS_MUSIC_CACHE", str(cache))
    binding = _extension_bindings.PackageBindings(CONTRACT)
    token = _extension_bindings.current.set(binding)
    try:
        entry = run_path(str(ROOT / "extension.py"))
        assert entry["extension"].to_declaration() == CONTRACT
    finally:
        _extension_bindings.current.reset(token)
    assert binding.callbacks.keys() == {f"tool:music.{name}" for name in TOOLS}
    assert cache.is_dir()
    # The engine writes samples and renders there, so the grant is read_write.
    assert binding.grants == [
        {"path": str(cache), "mode": "read_write", "reason": "Keep downloaded samples and renders."}
    ]


def test_a_jailed_worker_keeps_its_cache_in_the_user_home(monkeypatch, tmp_path):
    from vis_music.engine import cache_dir

    monkeypatch.delenv("VIS_MUSIC_CACHE", raising=False)
    monkeypatch.delenv("XDG_CACHE_HOME", raising=False)
    monkeypatch.setenv("HOME", str(tmp_path / "scratch"))
    monkeypatch.setenv("VIS_USER_HOME", str(tmp_path / "user"))
    assert cache_dir() == tmp_path / "user" / ".cache" / "vis-music"


def test_contract_matches_extension_schema():
    schema_dir = os.environ.get("VIS_EXTENSION_SCHEMA_DIR")
    if not schema_dir:
        pytest.skip("set VIS_EXTENSION_SCHEMA_DIR to the Vis contract schema directory")
    documents = [json.loads(path.read_text()) for path in Path(schema_dir).glob("*.json")]
    schemas = {doc["$id"]: Resource.from_contents(doc, default_specification=DRAFT202012) for doc in documents}
    registry = Registry().with_resources(schemas.items())
    contract_schema = schemas["https://vis.blockether.com/schema/extension.json"].contents
    Draft202012Validator(contract_schema, registry=registry).validate(CONTRACT)


def replay_python(music):
    results = []
    for call in FIXTURE["calls"]:
        args = [FIXTURE["track"] if arg == "$track" else arg for arg in call["args"]]
        if "error" in call:
            with pytest.raises(Exception) as caught:
                getattr(music, call["id"])(*args, **call.get("options", {}))
            assert call["error"] in str(caught.value).lower()
            results.append({"error": call["error"]})
        else:
            result = getattr(music, call["id"])(*args, **call.get("options", {}))
            data = json.loads(json.dumps(dataclasses.asdict(result)))
            Draft202012Validator(package_result(TOOLS[call["id"]]["result"])).validate(data)
            results.append(data)
    return results


@pytest.mark.skipif(not (shutil.which("bb") and shutil.which("node")), reason="needs Babashka and standalone Node.js")
def test_babashka_and_python_return_the_same_json(monkeypatch, tmp_path):
    monkeypatch.setenv("VIS_MUSIC_NO_AUDIO", "1")
    monkeypatch.setenv("VIS_MUSIC_OFFLINE", "1")
    monkeypatch.setenv("VIS_MUSIC_WEBAUDIO", str(webaudio()))
    monkeypatch.setenv("VIS_MUSIC_CACHE", str(tmp_path / "python-cache"))
    python = MusicTools(
        workspace_root=lambda: tmp_path,
        attach=lambda *_args, **_kw: {"id": "music-test-audio"},
    )
    try:
        expected = replay_python(python)
    finally:
        python._engine.shutdown()
    # Use the same path for both runtimes, without the Python files in it.
    shutil.rmtree(tmp_path / "songs")
    shutil.rmtree(tmp_path / "out")
    library = os.environ.get("VIS_LANG_INTERFACE_BB_SRC")
    classpath = os.pathsep.join(("src", "../src", "test", "test/resources", library)) if library else ""
    command = ["bb", "-cp", classpath, "-m", "vis-music.parity"] if library else ["bb", "parity"]
    done = subprocess.run(
        [*command, str(tmp_path)],
        capture_output=True,
        text=True,
        cwd=ROOT / "babashka",
        env=os.environ.copy(),
        timeout=120,
    )
    assert done.returncode == 0, done.stderr
    for call, actual, wanted in zip(FIXTURE["calls"], json.loads(done.stdout), expected, strict=True):
        assert actual == wanted, call
