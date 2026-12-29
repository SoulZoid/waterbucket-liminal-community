import unittest

from import_assets import atlas_triangles


def vertex(x, y, u, v):
    return (x, y, 0, 0, 0, 1, u, v)


def area(triangle):
    a, b, c = triangle
    return ((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2


class AtlasWrappingTest(unittest.TestCase):
    def test_split_preserves_surface_area_and_never_samples_outside_sprite(self):
        original = [vertex(0, 0, -0.5, -0.25), vertex(1, 0, 2, 0.25), vertex(0, 1, 0.5, 1.5)]
        for mode in (10497, 33648, 33071):
            with self.subTest(mode=mode):
                fragments = list(atlas_triangles(original, (mode, mode)))
                self.assertAlmostEqual(sum(map(area, fragments)), area(original))
                self.assertTrue(all(0 <= v[axis] <= 1 for t in fragments for v in t for axis in (6, 7)))

    def test_negative_mirrored_tile_reflects_while_repeat_wraps(self):
        original = [vertex(0, 0, -0.75, 0), vertex(1, 0, -0.25, 0), vertex(0, 1, -0.75, 1)]
        repeat, = atlas_triangles(original, (10497, 10497))
        mirror, = atlas_triangles(original, (33648, 10497))
        self.assertEqual([v[6] for v in repeat], [0.25, 0.75, 0.25])
        self.assertEqual([v[6] for v in mirror], [0.75, 0.25, 0.75])

    def test_clamped_axis_constant_on_boundary_does_not_duplicate_geometry(self):
        original = [vertex(0, 0, 0, -0.5), vertex(1, 0, 0, 0.5), vertex(0, 1, 0, 1.5)]
        fragments = list(atlas_triangles(original, (33071, 10497)))
        self.assertAlmostEqual(sum(map(area, fragments)), area(original))

    def test_large_repeat_count_is_rejected(self):
        original = [vertex(0, 0, 0, 0), vertex(1, 0, 65, 0), vertex(0, 1, 0, 1)]
        with self.assertRaises(ValueError):
            list(atlas_triangles(original, (10497, 10497)))


if __name__ == '__main__':
    unittest.main()
