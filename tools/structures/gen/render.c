// Isometrischer Voxel-Renderer fuer Struktur-Vorschauen (Raycast + Sonnenschatten).
// Eingabe: render <vox.bin> <out.ppm> <pixW> <pixH> <blocksPerPixel> <azimuthDeg> <elevDeg> [clipAxis clipVal]
// vox.bin: int32 W,H,L, int32 N, N*3 uint8 Farben, dann W*H*L uint8 (Index x + z*W + y*W*L), 0 = leer, 255 = Wasser
#include <stdio.h>
#include <stdlib.h>
#include <math.h>
#include <stdint.h>

static int W, H, L; static uint8_t *V; static uint8_t pal[256][3];
static int clipA = -1, clipV = 0;

static inline int get(int x, int y, int z) {
    if (x < 0 || y < 0 || z < 0 || x >= W || y >= H || z >= L) return 0;
    if (clipA == 0 && x > clipV) return 0;
    if (clipA == 2 && z > clipV) return 0;
    if (clipA == 1 && y > clipV) return 0;
    return V[x + z * W + (size_t)y * W * L];
}

// DDA: liefert Index des ersten getroffenen Voxels, Normale (0..5) und Distanz
static int trace(double ox, double oy, double oz, double dx, double dy, double dz, double maxT, int *face, double *tout, int skipWater) {
    int x = (int)floor(ox), y = (int)floor(oy), z = (int)floor(oz);
    int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
    double tdx = fabs(1 / dx), tdy = fabs(1 / dy), tdz = fabs(1 / dz);
    double tx = ((sx > 0 ? (x + 1 - ox) : (ox - x))) * tdx;
    double ty = ((sy > 0 ? (y + 1 - oy) : (oy - y))) * tdy;
    double tz = ((sz > 0 ? (z + 1 - oz) : (oz - z))) * tdz;
    double t = 0; int f = -1;
    while (t < maxT) {
        int v = get(x, y, z);
        if (v && !(skipWater && v == 255)) { *face = f; *tout = t; return v; }
        if (tx < ty && tx < tz) { x += sx; t = tx; tx += tdx; f = 0; }
        else if (ty < tz) { y += sy; t = ty; ty += tdy; f = 1; }
        else { z += sz; t = tz; tz += tdz; f = 2; }
    }
    return 0;
}

int main(int argc, char **argv) {
    if (argc < 8) { fprintf(stderr, "usage\n"); return 1; }
    FILE *f = fopen(argv[1], "rb"); int32_t hdr[4];
    fread(hdr, 4, 4, f); W = hdr[0]; H = hdr[1]; L = hdr[2]; int n = hdr[3];
    for (int i = 0; i < n; i++) fread(pal[i], 1, 3, f);
    pal[255][0] = 40; pal[255][1] = 90; pal[255][2] = 170;
    size_t N = (size_t)W * H * L; V = malloc(N); fread(V, 1, N, f); fclose(f);
    int PW = atoi(argv[3]), PH = atoi(argv[4]); double s = atof(argv[5]);
    double az = atof(argv[6]) * M_PI / 180, el = atof(argv[7]) * M_PI / 180;
    if (argc > 9) { clipA = atoi(argv[8]); clipV = atoi(argv[9]); }
    double dx = -cos(el) * cos(az), dz = -cos(el) * sin(az), dy = -sin(el);
    double rx = -sin(az), rz = cos(az);                 // rechts
    double ux = -dy * cos(az) * 0, uy = cos(el), uz = 0; // oben (vereinfacht unten berechnet)
    // up = right x dir
    ux = rz * dy - 0 * dz; uy = 0 * dx - rx * dy + (rz * dx - rx * dz) * 0; uz = 0;
    { double ax = rx, ay = 0, azz = rz; ux = ay * dz - azz * dy; uy = azz * dx - ax * dz; uz = ax * dy - ay * dx; }
    if (uy < 0) { ux = -ux; uy = -uy; uz = -uz; }
    double cx = W / 2.0, cy = H / 2.0, cz = L / 2.0, R = sqrt(W * W + H * H + L * L);
    double lx = -0.45, ly = -0.8, lz = -0.3; double ln = sqrt(lx*lx+ly*ly+lz*lz); lx/=ln; ly/=ln; lz/=ln;
    uint8_t *img = malloc((size_t)PW * PH * 3);
    for (int py = 0; py < PH; py++) for (int px = 0; px < PW; px++) {
        double a = (px - PW / 2.0) * s, b = (PH / 2.0 - py) * s;
        double ox = cx + rx * a + ux * b - dx * R, oy = cy + uy * b - dy * R, oz = cz + rz * a + uz * b - dz * R;
        // Strahl bis zur Box vorspulen
        double t0 = 0, t1 = 3 * R;
        double o[3] = {ox, oy, oz}, d[3] = {dx, dy, dz}, mx[3] = {W, H, L};
        for (int k = 0; k < 3; k++) { double ta = (0 - o[k]) / d[k], tb = (mx[k] - o[k]) / d[k]; if (ta > tb) { double t = ta; ta = tb; tb = t; } if (ta > t0) t0 = ta; if (tb < t1) t1 = tb; }
        double sky = 0.55 + 0.45 * (1.0 - (double)py / PH);
        uint8_t *p = img + ((size_t)py * PW + px) * 3;
        p[0] = 150 * sky + 60; p[1] = 185 * sky + 40; p[2] = 230 * sky + 20;
        if (t0 >= t1) continue;
        double sx0 = ox + dx * (t0 + 1e-4), sy0 = oy + dy * (t0 + 1e-4), sz0 = oz + dz * (t0 + 1e-4);
        int face; double t;
        int v = trace(sx0, sy0, sz0, dx, dy, dz, t1 - t0 + 1, &face, &t, 0);
        if (!v) continue;
        double hx = sx0 + dx * t, hy = sy0 + dy * t, hz = sz0 + dz * t;
        double shade = face == 1 ? 1.0 : (face == 0 ? 0.80 : 0.66);
        double c[3] = {pal[v][0], pal[v][1], pal[v][2]};
        if (v == 255) {   // Wasser: halbtransparent, Grund darunter durchscheinen lassen
            int f2; double t2; int v2 = trace(hx + dx * 1e-3, hy + dy * 1e-3, hz + dz * 1e-3, dx, dy, dz, 60, &f2, &t2, 1);
            if (v2) { double k = exp(-t2 / 10.0); for (int i = 0; i < 3; i++) c[i] = c[i] * (1 - k * 0.7) + pal[v2][i] * k * 0.7; }
            shade = 1.0;
        }
        // Schatten
        double nx = face == 0 ? -dx / fabs(dx) : 0, ny = face == 1 ? -dy / fabs(dy) : 0, nz = face == 2 ? -dz / fabs(dz) : 0;
        int fs; double ts;
        if (trace(hx + nx * 1e-3 - lx * 1e-3, hy + ny * 1e-3 - ly * 1e-3, hz + nz * 1e-3 - lz * 1e-3, -lx, -ly, -lz, 200, &fs, &ts, 0)) shade *= 0.62;
        // leichte Kantenabdunklung je Voxel
        double fx = hx - floor(hx), fy = hy - floor(hy), fz = hz - floor(hz);
        double e1 = face == 0 ? fmin(fmin(fy, 1 - fy), fmin(fz, 1 - fz)) : face == 1 ? fmin(fmin(fx, 1 - fx), fmin(fz, 1 - fz)) : fmin(fmin(fx, 1 - fx), fmin(fy, 1 - fy));
        if (e1 < 0.06 && s < 0.6) shade *= 0.9;
        for (int i = 0; i < 3; i++) { double q = c[i] * shade; p[i] = q > 255 ? 255 : (uint8_t)q; }
    }
    FILE *o = fopen(argv[2], "wb"); fprintf(o, "P6 %d %d 255\n", PW, PH); fwrite(img, 1, (size_t)PW * PH * 3, o); fclose(o);
    return 0;
}
