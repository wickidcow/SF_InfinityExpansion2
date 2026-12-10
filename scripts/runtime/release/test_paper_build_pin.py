import unittest

from paper_build_pin import select_stable

SHA = 'a' * 64


def build(number, channel='STABLE', sha=SHA):
    return {'id': number, 'channel': channel,
            'downloads': {'server:default': {'checksums': {'sha256': sha}}}}


class PaperBuildPinTest(unittest.TestCase):
    def test_selects_exact_stable_even_with_newer_build(self):
        self.assertEqual(select_stable([build(274), build(273)], 273, SHA), build(273))

    def test_unpinned_preserves_existing_stable_selection(self):
        self.assertEqual(select_stable([build(275, 'ALPHA'), build(274), build(273)]), build(274))

    def test_refuses_absent_unstable_duplicate_or_wrong_digest(self):
        for builds in ([build(274)], [build(273, 'ALPHA')], [build(273), build(273)],
                       [build(273, sha='b' * 64)]):
            with self.subTest(builds=builds), self.assertRaises(RuntimeError):
                select_stable(builds, 273, SHA)

    def test_refuses_partial_invalid_pins(self):
        for pin in ((273, None), (None, SHA), (273, 'bad')):
            with self.subTest(pin=pin), self.assertRaises(ValueError):
                select_stable([build(273)], *pin)


if __name__ == '__main__':
    unittest.main()
