import os
import tempfile
import unittest

from tools.ci import pins

SAMPLE = """\
# a comment
ramses.version=3.55
ramses.tag=v3.55
ramses.linux.asset=ramses-linux-x86_64-v3.55.tar.gz
ramses.linux.asset.pattern=ramses-linux-x86_64-v@VERSION@.tar.gz
ramses.windows.asset=ramses-windows-x86_64-v3.55.zip
ramses.windows.asset.pattern=ramses-windows-x86_64-v@VERSION@.zip
ramses.macos.asset=ramses-macos-arm64-v3.55.tar.gz
ramses.macos.asset.pattern=ramses-macos-arm64-v@VERSION@.tar.gz

helios.linux.asset.pattern=stepss-helios-linux-x86_64.tar.gz
helios.windows.asset.pattern=stepss-helios-windows-x64.zip
helios.macos.asset.pattern=stepss-helios-macos-arm64.tar.gz

uramses.source.url.pattern=https://github.com/SPS-L/stepss-uramses/archive/refs/tags/v@VERSION@.zip
"""


def write_sample(text=SAMPLE):
    handle, path = tempfile.mkstemp(suffix=".properties")
    with os.fdopen(handle, "w") as out:
        out.write(text)
    return path


class LoadTest(unittest.TestCase):
    def test_reads_key_value_pairs(self):
        props = pins.load(write_sample())
        self.assertEqual("3.55", props["ramses.version"])

    def test_drops_comments_and_blank_lines(self):
        path = write_sample("# only a comment\n\n   \nx.y=1\n")
        self.assertEqual({"x.y": "1"}, pins.load(path))

    def test_keeps_values_containing_equals(self):
        path = write_sample("x.url=https://example.invalid/?a=b\n")
        self.assertEqual("https://example.invalid/?a=b", pins.load(path)["x.url"])


class TagVersionTest(unittest.TestCase):
    def test_version_of_strips_leading_v(self):
        self.assertEqual("3.55", pins.version_of("v3.55"))

    def test_version_of_leaves_bare_version_alone(self):
        self.assertEqual("3.55", pins.version_of("3.55"))

    def test_tag_of_adds_leading_v(self):
        self.assertEqual("v3.55", pins.tag_of("3.55"))

    def test_round_trips(self):
        self.assertEqual("v1.2.0", pins.tag_of(pins.version_of("v1.2.0")))


class VersionKeyTest(unittest.TestCase):
    def test_parses_dotted_integers(self):
        self.assertEqual((3, 55), pins.version_key("3.55"))
        self.assertEqual((1, 2, 0), pins.version_key("1.2.0"))

    def test_orders_numerically_not_lexically(self):
        self.assertLess(pins.version_key("3.9"), pins.version_key("3.10"))

    def test_a_longer_version_with_an_equal_prefix_is_greater(self):
        self.assertLess(pins.version_key("3.55"), pins.version_key("3.55.1"))

    def test_a_non_integer_segment_is_incomparable(self):
        self.assertIsNone(pins.version_key("1.2.0-rc1"))
        self.assertIsNone(pins.version_key("3.55b"))
        self.assertIsNone(pins.version_key(""))
        self.assertIsNone(pins.version_key("nightly"))


class RamsesVersionTest(unittest.TestCase):
    def test_accepts_two_unpadded_whole_numbers(self):
        for version in ("4.7", "4.10", "5.0", "0.1", "10.20"):
            with self.subTest(version=version):
                self.assertTrue(pins.is_ramses_version(version))

    def test_refuses_everything_else(self):
        for version in (
            "4.07", "4.06", "5.00", "04.7", "4.7.1", "4", "4.", ".7", "",
            "v4.7", "4.7-rc1", "4.7\n", " 4.7", "+4.7", "4.\u0667",
        ):
            with self.subTest(version=version):
                self.assertFalse(pins.is_ramses_version(version))


class ExpandTest(unittest.TestCase):
    def test_substitutes_the_token(self):
        self.assertEqual(
            "ramses-linux-x86_64-v3.56.tar.gz",
            pins.expand("ramses-linux-x86_64-v@VERSION@.tar.gz", "3.56"),
        )

    def test_leaves_version_free_pattern_untouched(self):
        self.assertEqual(
            "stepss-helios-linux-x86_64.tar.gz",
            pins.expand("stepss-helios-linux-x86_64.tar.gz", "1.5.0"),
        )


class AssetNamesTest(unittest.TestCase):
    def test_expands_every_platform(self):
        props = pins.load(write_sample())
        self.assertEqual(
            {
                "windows": "ramses-windows-x86_64-v3.56.zip",
                "linux": "ramses-linux-x86_64-v3.56.tar.gz",
                "macos": "ramses-macos-arm64-v3.56.tar.gz",
            },
            pins.asset_names(props, "ramses", "3.56"),
        )

    def test_version_free_names_are_stable_across_versions(self):
        props = pins.load(write_sample())
        self.assertEqual(
            pins.asset_names(props, "helios", "1.4.1"),
            pins.asset_names(props, "helios", "9.9.9"),
        )

    def test_uramses_has_no_platform_assets(self):
        props = pins.load(write_sample())
        self.assertEqual({}, pins.asset_names(props, "uramses", "3.55"))

    def test_missing_pattern_raises(self):
        with self.assertRaises(KeyError):
            pins.asset_names(pins.load(write_sample()), "dyngraph", "1.2.0")


class UramsesUrlTest(unittest.TestCase):
    def test_expands_the_tag_in_the_url(self):
        props = pins.load(write_sample())
        self.assertEqual(
            "https://github.com/SPS-L/stepss-uramses/archive/refs/tags/v3.60.zip",
            pins.uramses_url(props, "3.60"),
        )

    def test_source_url_serves_any_pinned_name(self):
        props = pins.load(write_sample())
        self.assertEqual(
            pins.uramses_url(props, "3.60"),
            pins.source_url(props, "uramses", "3.60"),
        )

    def test_source_url_raises_on_an_unpinned_name(self):
        with self.assertRaises(KeyError):
            pins.source_url(pins.load(write_sample()), "kundur", "1.0.0")


class ExampleSetTest(unittest.TestCase):
    """Examples are pinned, but they are not components.

    Nothing here is cosmetic: bump.run walks COMPONENTS to build `changed` and
    EXAMPLES to build `refreshed`, and only `changed` sets `proceed` in
    release.yml. An example that leaked into COMPONENTS would publish a STEPSS
    release every time its repository was tagged.
    """

    def test_no_example_is_also_a_component(self):
        self.assertEqual(
            set(), set(pins.EXAMPLES) & set(pins.COMPONENTS)
        )

    def test_the_examples_are_the_four_bundled_ones(self):
        self.assertEqual(("kundur", "nordic", "five-bus", "six-bus"), pins.EXAMPLES)


TOOLCHAIN = """\
package my.stepss.platform;

public final class Toolchain {
    static void build() {
        s.add(new ToolSpec(RAMSES)
            .on(Platform.LINUX_X86_64, new ToolSpec.Payload(
                "payload/ramses-linux-x86_64-v3.55.tar.gz", ToolSpec.Kind.TGZ,
                "ramses", "dynsim", true)));
        s.add(new ToolSpec(URAMSES)
            .on(Platform.LINUX_X86_64, new ToolSpec.Payload(
                "payload/uramses-kit-v3.55.zip", URAMSES_DIR,
                java.util.Arrays.asList("build/"))));
    }
}
"""


def write_toolchain(text=TOOLCHAIN):
    handle, path = tempfile.mkstemp(suffix=".java")
    with os.fdopen(handle, "w") as out:
        out.write(text)
    return path


class SetValuesTest(unittest.TestCase):
    def test_updates_the_named_key(self):
        path = write_sample()
        pins.set_values(path, {"ramses.version": "3.56"})
        self.assertEqual("3.56", pins.load(path)["ramses.version"])

    def test_leaves_other_keys_alone(self):
        path = write_sample()
        pins.set_values(path, {"ramses.version": "3.56"})
        self.assertEqual("v3.55", pins.load(path)["ramses.tag"])

    def test_preserves_comments_and_blank_lines(self):
        path = write_sample()
        pins.set_values(path, {"ramses.version": "3.56"})
        with open(path) as handle:
            text = handle.read()
        self.assertIn("# a comment", text)
        self.assertIn("\n\nhelios.linux.asset.pattern=", text)

    def test_preserves_line_count(self):
        path = write_sample()
        before = len(open(path).readlines())
        pins.set_values(path, {"ramses.version": "3.56"})
        self.assertEqual(before, len(open(path).readlines()))

    def test_unknown_key_raises_and_writes_nothing(self):
        path = write_sample()
        original = open(path).read()
        with self.assertRaises(KeyError):
            pins.set_values(path, {"ramses.version": "3.56", "nope.version": "1"})
        self.assertEqual(original, open(path).read())


class RewriteToolchainTest(unittest.TestCase):
    def test_replaces_the_resource_name(self):
        path = write_toolchain()
        count = pins.rewrite_toolchain(
            path,
            {"ramses-linux-x86_64-v3.55.tar.gz": "ramses-linux-x86_64-v3.56.tar.gz"},
        )
        self.assertEqual(1, count)
        self.assertIn("payload/ramses-linux-x86_64-v3.56.tar.gz", open(path).read())

    def test_leaves_the_old_name_behind_nowhere(self):
        path = write_toolchain()
        pins.rewrite_toolchain(
            path,
            {"ramses-linux-x86_64-v3.55.tar.gz": "ramses-linux-x86_64-v3.56.tar.gz"},
        )
        self.assertNotIn("ramses-linux-x86_64-v3.55.tar.gz", open(path).read())

    def test_handles_the_uramses_kit_name(self):
        path = write_toolchain()
        count = pins.rewrite_toolchain(
            path, {"uramses-kit-v3.55.zip": "uramses-kit-v3.60.zip"}
        )
        self.assertEqual(1, count)
        self.assertIn("payload/uramses-kit-v3.60.zip", open(path).read())

    def test_unchanged_name_is_a_no_op(self):
        path = write_toolchain()
        count = pins.rewrite_toolchain(
            path,
            {"stepss-helios-linux-x86_64.tar.gz": "stepss-helios-linux-x86_64.tar.gz"},
        )
        self.assertEqual(0, count)

    def test_absent_old_name_raises_and_writes_nothing(self):
        path = write_toolchain()
        original = open(path).read()
        with self.assertRaises(ValueError):
            pins.rewrite_toolchain(path, {"not-there-v1.zip": "not-there-v2.zip"})
        self.assertEqual(original, open(path).read())


if __name__ == "__main__":
    unittest.main()
