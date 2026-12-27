import os
import shutil
import tempfile
import unittest

from tools.ci import bump, pins, upstream

PROPERTIES = """\
# header comment
ramses.version=3.55
ramses.repo=SPS-L/stepss-ramses
ramses.tag=v3.55
ramses.windows.asset=ramses-windows-x86_64-v3.55.zip
ramses.windows.asset.pattern=ramses-windows-x86_64-v@VERSION@.zip
ramses.windows.sha256=aaa
ramses.linux.asset=ramses-linux-x86_64-v3.55.tar.gz
ramses.linux.asset.pattern=ramses-linux-x86_64-v@VERSION@.tar.gz
ramses.linux.sha256=bbb
ramses.macos.asset=ramses-macos-arm64-v3.55.tar.gz
ramses.macos.asset.pattern=ramses-macos-arm64-v@VERSION@.tar.gz
ramses.macos.sha256=ccc

dyngraph.version=1.1.0
dyngraph.repo=SPS-L/stepss-dyngraph
dyngraph.tag=v1.1.0
dyngraph.windows.asset=dyngraph-windows-x86_64-v1.1.0.zip
dyngraph.windows.asset.pattern=dyngraph-windows-x86_64-v@VERSION@.zip
dyngraph.windows.sha256=ddd
dyngraph.linux.asset=dyngraph-linux-x86_64-v1.1.0.tar.gz
dyngraph.linux.asset.pattern=dyngraph-linux-x86_64-v@VERSION@.tar.gz
dyngraph.linux.sha256=eee
dyngraph.macos.asset=dyngraph-macos-arm64-v1.1.0.tar.gz
dyngraph.macos.asset.pattern=dyngraph-macos-arm64-v@VERSION@.tar.gz
dyngraph.macos.sha256=fff

uramses.version=3.55
uramses.repo=SPS-L/stepss-uramses
uramses.tag=v3.55
uramses.source.url=https://github.com/SPS-L/stepss-uramses/archive/refs/tags/v3.55.zip
uramses.source.url.pattern=https://github.com/SPS-L/stepss-uramses/archive/refs/tags/v@VERSION@.zip
uramses.manifest.sha256=old-manifest

kundur.version=1.0.0
kundur.repo=SPS-L/stepss-Kundur-Two-Area-System
kundur.tag=v1.0.0
kundur.source.url=https://github.com/SPS-L/stepss-Kundur-Two-Area-System/archive/refs/tags/v1.0.0.zip
kundur.source.url.pattern=https://github.com/SPS-L/stepss-Kundur-Two-Area-System/archive/refs/tags/v@VERSION@.zip
kundur.manifest.sha256=old-kundur-manifest
"""

TOOLCHAIN = """\
"payload/ramses-windows-x86_64-v3.55.zip"
"payload/ramses-linux-x86_64-v3.55.tar.gz"
"payload/ramses-macos-arm64-v3.55.tar.gz"
"payload/dyngraph-windows-x86_64-v1.1.0.zip"
"payload/dyngraph-linux-x86_64-v1.1.0.tar.gz"
"payload/dyngraph-macos-arm64-v1.1.0.tar.gz"
"payload/uramses-kit-v3.55.zip"
"""


def release(tag, assets, name="Some release", body="Notes."):
    return upstream.Release(
        tag=tag,
        name=name,
        body=body,
        url="https://example.invalid/" + tag,
        published="2026-08-08",
        assets=assets,
    )


class FakeUpstream(object):
    """A stand-in for tools.ci.upstream with no network and no processes."""

    def __init__(self, releases):
        self.releases = releases
        self.downloaded = []

    def latest_release(self, repo):
        return self.releases[repo]

    def download_asset(self, repo, tag, asset, dest_dir):
        self.downloaded.append(asset)
        path = os.path.join(dest_dir, asset)
        if not os.path.isdir(dest_dir):
            os.makedirs(dest_dir)
        with open(path, "wb") as handle:
            handle.write(b"payload-" + asset.encode())
        return path

    def download_url(self, url, dest):
        self.downloaded.append(os.path.basename(dest))
        directory = os.path.dirname(dest)
        if directory and not os.path.isdir(directory):
            os.makedirs(directory)
        with open(dest, "wb") as handle:
            handle.write(b"uramses")
        return dest

    def sha256_file(self, path):
        return "sha-of-" + os.path.basename(path)

    def uramses_manifest_digest(self, archive, repo_root):
        return "new-manifest"

    def example_manifest_digest(self, archive, repo_root, example):
        return "new-%s-manifest" % example


ASSET_PATTERNS = {
    "windows": "%s-windows-x86_64-v%s.zip",
    "linux": "%s-linux-x86_64-v%s.tar.gz",
    "macos": "%s-macos-arm64-v%s.tar.gz",
}


def assets_of(component, version):
    return [
        ASSET_PATTERNS[platform] % (component, version) for platform in pins.PLATFORMS
    ]


DYNGRAPH_1_2_0 = [
    "dyngraph-windows-x86_64-v1.2.0.zip",
    "dyngraph-linux-x86_64-v1.2.0.tar.gz",
    "dyngraph-macos-arm64-v1.2.0.tar.gz",
]

DYNGRAPH_1_1_0 = [
    "dyngraph-windows-x86_64-v1.1.0.zip",
    "dyngraph-linux-x86_64-v1.1.0.tar.gz",
    "dyngraph-macos-arm64-v1.1.0.tar.gz",
]


class BumpTestCase(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.mkdtemp(prefix="bump-test-")
        self.addCleanup(shutil.rmtree, self.root, True)
        self.properties = os.path.join(self.root, "versions.properties")
        open(self.properties, "w").write(PROPERTIES)
        toolchain_dir = os.path.join(self.root, "src", "my", "stepss", "platform")
        os.makedirs(toolchain_dir)
        self.toolchain = os.path.join(toolchain_dir, "Toolchain.java")
        open(self.toolchain, "w").write(TOOLCHAIN)

    def upstream_with(
        self,
        dyngraph_tag="v1.1.0",
        dyngraph_assets=None,
        uramses="v3.55",
        ramses_tag="v3.55",
        kundur="v1.0.0",
    ):
        return FakeUpstream(
            {
                "SPS-L/stepss-ramses": release(
                    ramses_tag, assets_of("ramses", pins.version_of(ramses_tag))
                ),
                "SPS-L/stepss-dyngraph": release(
                    dyngraph_tag,
                    DYNGRAPH_1_1_0 if dyngraph_assets is None else dyngraph_assets,
                ),
                "SPS-L/stepss-uramses": release(uramses, []),
                # Matches the pin by default, so the examples are inert in every
                # test that is not about them.
                "SPS-L/stepss-Kundur-Two-Area-System": release(kundur, []),
            }
        )

    def repin(self, component, version):
        """Move a component's pin, assets and payload names to `version`."""
        props = pins.load(self.properties)
        updates = {
            "%s.version" % component: version,
            "%s.tag" % component: "v" + version,
        }
        renames = {}
        for platform, name in pins.asset_names(props, component, version).items():
            key = "%s.%s.asset" % (component, platform)
            updates[key] = name
            renames[props[key]] = name
        if component == "uramses":
            old = props["uramses.version"]
            renames["uramses-kit-v%s.zip" % old] = "uramses-kit-v%s.zip" % version
        pins.set_values(self.properties, updates)
        pins.rewrite_toolchain(self.toolchain, renames)


class NoChangeTest(BumpTestCase):
    def test_reports_nothing_changed(self):
        summary = bump.run(self.root, up=self.upstream_with())
        self.assertEqual([], summary["changed"])

    def test_reports_nothing_skipped(self):
        summary = bump.run(self.root, up=self.upstream_with())
        self.assertEqual([], summary["skipped"])

    def test_downloads_nothing(self):
        fake = self.upstream_with()
        bump.run(self.root, up=fake)
        self.assertEqual([], fake.downloaded)

    def test_leaves_the_files_untouched(self):
        original = open(self.properties).read()
        bump.run(self.root, up=self.upstream_with())
        self.assertEqual(original, open(self.properties).read())


class ChangeTest(BumpTestCase):
    def test_reports_the_changed_component(self):
        summary = bump.run(
            self.root,
            up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0),
        )
        self.assertEqual(1, len(summary["changed"]))
        self.assertEqual(
            {
                "component": "dyngraph",
                "old_version": "1.1.0",
                "new_version": "1.2.0",
                "old_tag": "v1.1.0",
                "new_tag": "v1.2.0",
                "title": "Some release",
                "body": "Notes.",
                "url": "https://example.invalid/v1.2.0",
                "published": "2026-08-08",
            },
            summary["changed"][0],
        )

    def test_carries_the_upstream_notes(self):
        summary = bump.run(
            self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0)
        )
        self.assertEqual("Notes.", summary["changed"][0]["body"])
        self.assertEqual("2026-08-08", summary["changed"][0]["published"])

    def test_rewrites_the_pins(self):
        bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        props = pins.load(self.properties)
        self.assertEqual("1.2.0", props["dyngraph.version"])
        self.assertEqual("v1.2.0", props["dyngraph.tag"])
        self.assertEqual(
            "dyngraph-linux-x86_64-v1.2.0.tar.gz", props["dyngraph.linux.asset"]
        )
        self.assertEqual(
            "sha-of-dyngraph-linux-x86_64-v1.2.0.tar.gz",
            props["dyngraph.linux.sha256"],
        )

    def test_rewrites_toolchain(self):
        bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        text = open(self.toolchain).read()
        self.assertIn("payload/dyngraph-linux-x86_64-v1.2.0.tar.gz", text)
        self.assertNotIn("v1.1.0", text)

    def test_leaves_unchanged_components_alone(self):
        bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        props = pins.load(self.properties)
        self.assertEqual("3.55", props["ramses.version"])
        self.assertEqual("aaa", props["ramses.windows.sha256"])

    def test_preserves_the_header_comment(self):
        bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        self.assertIn("# header comment", open(self.properties).read())


class DowngradeTest(BumpTestCase):
    """A version that differs from the pin is not automatically an upgrade.

    GitHub answers "latest release" with the most recently *created* one, so a
    backport cut after a newer release is what the bumper sees. Re-pinning to
    it would rebuild STEPSS on older components and publish the result with
    --latest, demoting the real newest release - and nothing between here and
    `gh release create` looks at version numbers again. The releases below
    deliberately carry no assets at all: if the refusal ever moved to after
    asset validation, these would fail with AssetNotFound instead of passing.
    """

    def test_a_backport_is_not_bumped(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.0.9", []))
        self.assertEqual([], summary["changed"])

    def test_a_backport_is_reported_as_skipped(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.0.9", []))
        self.assertEqual(1, len(summary["skipped"]))
        entry = summary["skipped"][0]
        self.assertEqual("dyngraph", entry["component"])
        self.assertEqual("1.1.0", entry["pinned_version"])
        self.assertEqual("1.0.9", entry["upstream_version"])
        self.assertIn("sorts below", entry["reason"])

    def test_a_backport_leaves_the_files_untouched(self):
        original_properties = open(self.properties).read()
        original_toolchain = open(self.toolchain).read()
        bump.run(self.root, up=self.upstream_with("v1.0.9", []))
        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(original_toolchain, open(self.toolchain).read())

    def test_a_higher_version_is_still_bumped(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        self.assertEqual(["dyngraph"], [e["component"] for e in summary["changed"]])
        self.assertEqual([], summary["skipped"])
        self.assertEqual("1.2.0", pins.load(self.properties)["dyngraph.version"])

    def test_an_added_segment_is_an_upgrade(self):
        # 1.2 < 1.2.1: equal common prefix, so the longer version wins.
        self.repin("dyngraph", "1.2")
        summary = bump.run(
            self.root, up=self.upstream_with("v1.2.1", assets_of("dyngraph", "1.2.1"))
        )
        self.assertEqual(["dyngraph"], [e["component"] for e in summary["changed"]])
        self.assertEqual([], summary["skipped"])
        self.assertEqual("1.2.1", pins.load(self.properties)["dyngraph.version"])

    def test_a_dropped_segment_is_a_downgrade(self):
        # ...and the same comparison the other way round: pinned at 1.2.1,
        # upstream answering v1.2 is a backport, not a new release.
        self.repin("dyngraph", "1.2.1")
        summary = bump.run(
            self.root, up=self.upstream_with("v1.2", assets_of("dyngraph", "1.2"))
        )
        self.assertEqual([], summary["changed"])
        self.assertEqual("dyngraph", summary["skipped"][0]["component"])
        self.assertEqual("1.2.1", pins.load(self.properties)["dyngraph.version"])

    def test_an_unparseable_upstream_version_is_skipped(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.2.0-rc1", []))
        self.assertEqual([], summary["changed"])
        entry = summary["skipped"][0]
        self.assertEqual("1.2.0-rc1", entry["upstream_version"])
        self.assertIn("indeterminate", entry["reason"])

    def test_an_unparseable_upstream_version_leaves_the_files_untouched(self):
        original_properties = open(self.properties).read()
        original_toolchain = open(self.toolchain).read()
        bump.run(self.root, up=self.upstream_with("v1.2.0-rc1", []))
        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(original_toolchain, open(self.toolchain).read())

    def test_an_unparseable_pinned_version_is_skipped(self):
        # The other half of the same guard: whatever "1.1.0-hotfix" was, a
        # numeric upstream version cannot be shown to be newer than it.
        pins.set_values(self.properties, {"dyngraph.version": "1.1.0-hotfix"})
        summary = bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        self.assertEqual([], summary["changed"])
        entry = summary["skipped"][0]
        self.assertEqual("1.1.0-hotfix", entry["pinned_version"])
        self.assertIn("indeterminate", entry["reason"])

    def test_a_skipped_component_does_not_block_another_bump(self):
        summary = bump.run(
            self.root, up=self.upstream_with("v1.0.9", [], uramses="v3.60")
        )
        self.assertEqual(["uramses"], [e["component"] for e in summary["changed"]])
        self.assertEqual(["dyngraph"], [e["component"] for e in summary["skipped"]])
        props = pins.load(self.properties)
        self.assertEqual("3.60", props["uramses.version"])
        self.assertEqual("1.1.0", props["dyngraph.version"])


class RamsesNumberTest(BumpTestCase):
    """RAMSES and URAMSES tags are vMAJOR.MINOR without zero padding.

    The pin itself may be a padded number (4.06): only a tag that differs from
    the pin is checked. Every release here carries the assets its tag implies,
    so a refusal comes from the number and from nothing else.
    """

    def setUp(self):
        super(RamsesNumberTest, self).setUp()
        self.pin_both("4.06")

    def pin_both(self, version):
        for component in bump.RAMSES_NUMBERED:
            self.repin(component, version)

    def bump_to(self, ramses="v4.06", uramses="v4.06", **others):
        return bump.run(
            self.root,
            up=self.upstream_with(ramses_tag=ramses, uramses=uramses, **others),
        )

    def assert_refused(self, component, tag, reason):
        original_properties = open(self.properties).read()
        original_toolchain = open(self.toolchain).read()
        summary = self.bump_to(**{component: tag})
        self.assertEqual([], summary["changed"])
        self.assertEqual([component], [e["component"] for e in summary["skipped"]])
        self.assertEqual(
            pins.version_of(tag), summary["skipped"][0]["upstream_version"]
        )
        self.assertIn(reason, summary["skipped"][0]["reason"])
        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(original_toolchain, open(self.toolchain).read())

    def test_an_unpadded_newer_number_is_bumped(self):
        for version in ("4.7", "4.10", "5.0"):
            with self.subTest(version=version):
                self.pin_both("4.06")
                tag = "v" + version
                summary = self.bump_to(ramses=tag, uramses=tag)
                self.assertEqual(
                    ["ramses", "uramses"], [e["component"] for e in summary["changed"]]
                )
                self.assertEqual([], summary["skipped"])
                props = pins.load(self.properties)
                self.assertEqual(version, props["ramses.version"])
                self.assertEqual(tag, props["ramses.tag"])
                self.assertEqual(version, props["uramses.version"])

    def test_a_number_of_another_shape_is_refused(self):
        for component in bump.RAMSES_NUMBERED:
            for tag in ("v4.07", "v4.7.1", "v5.00", "v04.7", "v5"):
                with self.subTest(component=component, tag=tag):
                    self.assert_refused(component, tag, "vMAJOR.MINOR")

    def test_the_pinned_number_in_another_spelling_is_refused(self):
        for component in bump.RAMSES_NUMBERED:
            with self.subTest(component=component):
                self.assert_refused(component, "v4.6", "same version")

    def test_the_parts_are_ordered_as_whole_numbers(self):
        for component in bump.RAMSES_NUMBERED:
            with self.subTest(component=component):
                self.assert_refused(component, "v4.1", "sorts below")

    def test_nine_is_older_than_ten(self):
        self.pin_both("4.10")
        summary = self.bump_to(ramses="v4.9", uramses="v4.10")
        self.assertEqual([], summary["changed"])
        self.assertIn("sorts below", summary["skipped"][0]["reason"])
        self.assertEqual("4.10", pins.load(self.properties)["ramses.version"])

    def test_an_unchanged_padded_pin_does_not_block_another_component(self):
        summary = self.bump_to(dyngraph_tag="v1.2.0", dyngraph_assets=DYNGRAPH_1_2_0)
        self.assertEqual(["dyngraph"], [e["component"] for e in summary["changed"]])
        self.assertEqual([], summary["skipped"])
        props = pins.load(self.properties)
        self.assertEqual("4.06", props["ramses.version"])
        self.assertEqual("4.06", props["uramses.version"])


class MultipleChangesTest(BumpTestCase):
    def test_changed_entries_follow_component_order(self):
        # dyngraph and uramses both move; ramses does not. pins.COMPONENTS
        # orders them ramses, helios, dyngraph, codegen, uramses, so dyngraph
        # must precede uramses in the summary regardless of iteration or dict
        # order upstream.
        summary = bump.run(
            self.root,
            up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0, uramses="v3.60"),
        )
        self.assertEqual(
            ["dyngraph", "uramses"],
            [entry["component"] for entry in summary["changed"]],
        )


class UramsesTest(BumpTestCase):
    def test_rewrites_url_and_manifest_digest(self):
        summary = bump.run(self.root, up=self.upstream_with(uramses="v3.60"))
        self.assertEqual("uramses", summary["changed"][0]["component"])
        props = pins.load(self.properties)
        self.assertEqual("3.60", props["uramses.version"])
        self.assertEqual(
            "https://github.com/SPS-L/stepss-uramses/archive/refs/tags/v3.60.zip",
            props["uramses.source.url"],
        )
        self.assertEqual("new-manifest", props["uramses.manifest.sha256"])

    def test_rewrites_the_kit_resource_name(self):
        bump.run(self.root, up=self.upstream_with(uramses="v3.60"))
        self.assertIn("payload/uramses-kit-v3.60.zip", open(self.toolchain).read())


HOTFIX_ASSET = "dyngraph-linux-x86_64-v1.1.0-hotfix2.tar.gz"


class RecordedAssetNameTest(BumpTestCase):
    """The rename starts from the recorded asset name, not a re-expanded pattern.

    versions.properties records what was last pinned in <component>.<platform>
    .asset, and Toolchain.java names exactly that string. Those two are the
    contract; the pattern is only how the *next* name is derived. They can
    legitimately disagree with what the pattern would produce at the old
    version - upstream re-cut one platform's asset under a different name, or
    the pattern was edited after the pin - and every other fixture here has
    them agreeing, so re-expanding the pattern at old_version passes those
    tests while being wrong.

    This fixture makes them diverge on purpose: dyngraph's linux pin records a
    -hotfix2 asset no pattern expansion produces. A bumper that re-expanded the
    pattern would try to rename payload/dyngraph-linux-x86_64-v1.1.0.tar.gz,
    which this Toolchain.java does not contain - failing loudly here, and, were
    that check ever relaxed, leaving Toolchain.java naming a payload the build
    no longer stages. That is the silent-wrong-binary case the whole design
    exists to prevent.
    """

    def setUp(self):
        super(RecordedAssetNameTest, self).setUp()
        pins.set_values(self.properties, {"dyngraph.linux.asset": HOTFIX_ASSET})
        text = open(self.toolchain).read().replace(
            "payload/dyngraph-linux-x86_64-v1.1.0.tar.gz", "payload/" + HOTFIX_ASSET
        )
        open(self.toolchain, "w").write(text)

    def test_renames_the_recorded_payload_name(self):
        bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        text = open(self.toolchain).read()
        self.assertIn("payload/dyngraph-linux-x86_64-v1.2.0.tar.gz", text)
        self.assertNotIn("hotfix2", text)

    def test_records_the_pattern_expanded_new_name(self):
        bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))
        self.assertEqual(
            "dyngraph-linux-x86_64-v1.2.0.tar.gz",
            pins.load(self.properties)["dyngraph.linux.asset"],
        )

    def test_downloads_the_pattern_expanded_new_name(self):
        fake = self.upstream_with("v1.2.0", DYNGRAPH_1_2_0)
        bump.run(self.root, up=fake)
        self.assertIn("dyngraph-linux-x86_64-v1.2.0.tar.gz", fake.downloaded)
        self.assertNotIn(HOTFIX_ASSET, fake.downloaded)


class MissingAssetTest(BumpTestCase):
    def test_renamed_asset_raises_rather_than_guessing(self):
        renamed = [
            "dyngraph-win64-1.2.0.zip",
            "dyngraph-linux-x86_64-v1.2.0.tar.gz",
            "dyngraph-macos-arm64-v1.2.0.tar.gz",
        ]
        with self.assertRaises(bump.AssetNotFound) as caught:
            bump.run(self.root, up=self.upstream_with("v1.2.0", renamed))
        message = str(caught.exception)
        self.assertIn("dyngraph-windows-x86_64-v1.2.0.zip", message)
        self.assertIn("dyngraph-win64-1.2.0.zip", message)

    def test_writes_nothing_when_an_asset_is_missing(self):
        original_properties = open(self.properties).read()
        original_toolchain = open(self.toolchain).read()
        renamed = ["only-this.zip"]
        with self.assertRaises(bump.AssetNotFound):
            bump.run(self.root, up=self.upstream_with("v1.2.0", renamed))
        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(original_toolchain, open(self.toolchain).read())


class ReleaseStillUploadingTest(BumpTestCase):
    """A release published with no assets yet is left for its own dispatch."""

    def test_an_empty_release_does_not_raise(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.2.0", []))
        self.assertEqual([], summary["changed"])

    def test_it_is_reported_as_pending(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.2.0", []))
        self.assertEqual(
            [
                {
                    "component": "dyngraph",
                    "pinned_version": "1.1.0",
                    "upstream_version": "1.2.0",
                }
            ],
            summary["pending"],
        )

    def test_it_files_no_issue(self):
        summary = bump.run(self.root, up=self.upstream_with("v1.2.0", []))
        self.assertEqual([], summary["skipped"])

    def test_it_writes_and_downloads_nothing(self):
        original_properties = open(self.properties).read()
        original_toolchain = open(self.toolchain).read()
        fake = self.upstream_with("v1.2.0", [])
        bump.run(self.root, up=fake)
        self.assertEqual([], fake.downloaded)
        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(original_toolchain, open(self.toolchain).read())

    def test_another_component_still_bumps(self):
        # One component's dispatch arrives while another component's release
        # is still uploading.
        fake = self.upstream_with("v1.2.0", [], ramses_tag="v3.56")
        summary = bump.run(self.root, up=fake)
        self.assertEqual(["ramses"], [e["component"] for e in summary["changed"]])
        self.assertEqual(["dyngraph"], [e["component"] for e in summary["pending"]])

    def test_uramses_is_never_pending(self):
        # URAMSES never has assets, so an empty list must not hold it back.
        summary = bump.run(
            self.root, up=self.upstream_with(uramses="v3.56", ramses_tag="v3.56")
        )
        self.assertEqual([], summary["pending"])
        self.assertIn("uramses", [e["component"] for e in summary["changed"]])

    def test_nothing_pending_when_nothing_moved(self):
        summary = bump.run(self.root, up=self.upstream_with())
        self.assertEqual([], summary["pending"])


class ToolchainDriftTest(BumpTestCase):
    def test_stale_toolchain_entry_leaves_both_files_untouched(self):
        # Simulate Toolchain.java having already drifted from
        # versions.properties: the payload name it carries for
        # dyngraph-linux no longer matches dyngraph.linux.asset.
        drifted = open(self.toolchain).read().replace(
            "payload/dyngraph-linux-x86_64-v1.1.0.tar.gz",
            "payload/dyngraph-linux-x86_64-v0.9.0.tar.gz",
        )
        open(self.toolchain, "w").write(drifted)
        original_properties = open(self.properties).read()

        with self.assertRaises(ValueError):
            bump.run(self.root, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0))

        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(drifted, open(self.toolchain).read())


class DryRunTest(BumpTestCase):
    def test_reports_the_change(self):
        summary = bump.run(
            self.root, dry_run=True, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0)
        )
        self.assertEqual("dyngraph", summary["changed"][0]["component"])

    def test_writes_nothing(self):
        original_properties = open(self.properties).read()
        original_toolchain = open(self.toolchain).read()
        bump.run(
            self.root, dry_run=True, up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0)
        )
        self.assertEqual(original_properties, open(self.properties).read())
        self.assertEqual(original_toolchain, open(self.toolchain).read())

    def test_downloads_nothing(self):
        fake = self.upstream_with("v1.2.0", DYNGRAPH_1_2_0)
        bump.run(self.root, dry_run=True, up=fake)
        self.assertEqual([], fake.downloaded)


class ExampleTest(BumpTestCase):
    """A bundled example moving is a refresh, never a reason to publish.

    release.yml derives `proceed` from `changed` alone, so everything here turns
    on examples landing in `refreshed` instead. If they were ever folded into
    `changed`, a typo fix in an example repository's README would cut a STEPSS
    release, rebuild three installers and rebuild the APT archive.
    """

    def test_an_example_release_does_not_count_as_a_change(self):
        summary = bump.run(self.root, up=self.upstream_with(kundur="v1.1.0"))
        self.assertEqual([], summary["changed"])

    def test_it_is_reported_as_refreshed(self):
        summary = bump.run(self.root, up=self.upstream_with(kundur="v1.1.0"))
        self.assertEqual(
            {
                "example": "kundur",
                "old_version": "1.0.0",
                "new_version": "1.1.0",
                "new_tag": "v1.1.0",
                "url": "https://example.invalid/v1.1.0",
                "published": "2026-08-08",
            },
            summary["refreshed"][0],
        )

    def test_the_pin_is_rewritten(self):
        bump.run(self.root, up=self.upstream_with(kundur="v1.1.0"))
        props = pins.load(self.properties)
        self.assertEqual("1.1.0", props["kundur.version"])
        self.assertEqual("v1.1.0", props["kundur.tag"])
        self.assertEqual("new-kundur-manifest", props["kundur.manifest.sha256"])
        self.assertIn("/v1.1.0.zip", props["kundur.source.url"])

    def test_toolchain_is_untouched(self):
        """The packed payload name carries no version, so there is nothing to rewrite."""
        original = open(self.toolchain).read()
        bump.run(self.root, up=self.upstream_with(kundur="v1.1.0"))
        self.assertEqual(original, open(self.toolchain).read())

    def test_the_archive_lands_under_its_versioned_name(self):
        fake = self.upstream_with(kundur="v1.1.0")
        bump.run(self.root, up=fake)
        self.assertEqual(["example-kundur-1.1.0.zip.part"], fake.downloaded)
        self.assertTrue(
            os.path.isfile(
                os.path.join(self.root, "payload-cache", "example-kundur-1.1.0.zip")
            )
        )

    def test_a_component_and_an_example_move_together(self):
        summary = bump.run(
            self.root,
            up=self.upstream_with("v1.2.0", DYNGRAPH_1_2_0, kundur="v1.1.0"),
        )
        self.assertEqual("dyngraph", summary["changed"][0]["component"])
        self.assertEqual("kundur", summary["refreshed"][0]["example"])
        props = pins.load(self.properties)
        self.assertEqual("1.2.0", props["dyngraph.version"])
        self.assertEqual("1.1.0", props["kundur.version"])

    def test_a_downgrade_is_refused_like_any_other(self):
        summary = bump.run(self.root, up=self.upstream_with(kundur="v0.9.0"))
        self.assertEqual([], summary["refreshed"])
        self.assertEqual("kundur", summary["skipped"][0]["component"])
        self.assertEqual("1.0.0", pins.load(self.properties)["kundur.version"])

    def test_dry_run_writes_and_downloads_nothing(self):
        original = open(self.properties).read()
        fake = self.upstream_with(kundur="v1.1.0")
        summary = bump.run(self.root, dry_run=True, up=fake)
        self.assertEqual("kundur", summary["refreshed"][0]["example"])
        self.assertEqual([], fake.downloaded)
        self.assertEqual(original, open(self.properties).read())


if __name__ == "__main__":
    unittest.main()
