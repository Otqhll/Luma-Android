// Tileable disk emission map. Horizontal coordinates wrap around the black hole.
// The vertical coordinate is logarithmic in distance from the center.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <random>
int main() {
    std::mt19937 random(236);
    std::uniform_real_distribution<double> phase(0, 6.28318530718);
    constexpr int width = 1024, height = 512;
    double freq[80], seed[80];
    for (int i = 0; i < 80; ++i) {
        seed[i] = phase(random);
        freq[i] = phase(random) * std::pow(1.055, i) * 5;
    }
    for (int r = 0; r < height; ++r) {
        double y = (r + .5) / height;
        for (int j = 0; j < width; ++j) {
            double x = (j + .5) / width * 6.28318530718;
            double f = 0, g = 0;
            for (int i = 0; i < 80; ++i) {
                f += sin(freq[i] * y + seed[i] + x * (i % 7) + sin(x * 2 + seed[i] + y * 11) * .85);
                g += sin(freq[i] * y * 1.35 + seed[i]);
            }
            double heat = .92 - y * .78 + .036 * f + .021 * g;
            double fade = std::min(1., y * 65) * std::min(1., (1 - y) * 4);
            double alpha = std::clamp(.35 + heat, .12, 1.) * fade;
            for (double v : {heat * 2.7 + .17, heat * 1.3 - .075, heat * 1.04 - .26, alpha})
                putchar(std::lround(255 * std::clamp(v, 0., 1.)));
        }
    }
}
