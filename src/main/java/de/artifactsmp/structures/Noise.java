package de.artifactsmp.structures;

/** Glattes Zufallsrauschen 0..1, haengt nur von Ort und Seed ab. */
final class Noise {
    private Noise() {
    }

    static double at(int x, int y, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29; h *= 0x94D049BB133111EBL; h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    private static double smooth(double u, double v, long seed) {
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        double fu = u - iu, fv = v - iv;
        fu = fu * fu * (3 - 2 * fu); fv = fv * fv * (3 - 2 * fv);
        double a = at(iu, iv, seed), b = at(iu + 1, iv, seed), c = at(iu, iv + 1, seed), d = at(iu + 1, iv + 1, seed);
        return (a + (b - a) * fu) * (1 - fv) + (c + (d - c) * fu) * fv;
    }

    static double fbm(double u, double v, long seed) {
        return smooth(u, v, seed) * 0.65 + smooth(u * 2.3, v * 2.3, seed + 7) * 0.35;
    }
}
