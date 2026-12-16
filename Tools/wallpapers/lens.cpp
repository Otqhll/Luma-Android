// Preproject the two visible images of the disk with Eric Bruneton's TraceRay.
// Compile against his original black_hole/preprocess/functions.cc, see README.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <stdexcept>
#include <vector>

#include "black_hole/preprocess/functions.h"

using black_hole::preprocess::Real;
using dimensional::Angle;
using dimensional::rad;
namespace bh = black_hole::preprocess;

namespace {
bh::RayDeflectionTexture deflection;
bh::RayInverseRadiusTexture inverse;
constexpr double camera = 45;
constexpr int sectors = 192, rows = 22;
constexpr double inner = 3.025, outer = 15.0;
constexpr double pi = 3.141592653589793;

double intersect(double impact, double alpha, int image) {
    Real u0, u1, t0, t1, a0, a1;
    Angle p0, p1;
    bh::TraceRay(deflection, inverse, camera, (pi - atan(impact / camera)) * rad, alpha * rad,
                 1 / inner, 1 / outer, u0, p0, t0, a0, u1, p1, t1, a1);
    double target = alpha + image * pi;
    if (u0() > 0 && fabs(p0.to(rad) - target) < .001) return 1 / u0();
    if (u1() > 0 && fabs(p1.to(rad) - target) < .001) return 1 / u1();
    return 0;
}

// Store one projected coordinate for each radius. Near the critical curve the
// secondary image is very narrow, so sample more densely there.
std::vector<float> projection(int image, double beta, double phi) {
    double alpha = acos(cos(beta) * cos(phi));
    double x = sin(phi) / sin(alpha), y = cos(phi) * sin(beta) / sin(alpha);
    std::vector<float> xy((rows + 1) * 2);
    int row = rows;
    double prev = 1e5, last = 35;
    for (double b = 30; b >= .05 && row >= 0;
         b -= image ? (b > 5 ? .028 : (b > 3 ? .003 : .00035)) : .018) {
        double r = intersect(b, alpha, image);
        if (r <= 0) continue;
        while (row >= 0) {
            double target = inner * pow(outer / inner, double(row) / rows);
            if (r > target) break;
            double radius = b + (last - b) * (target - r) / (prev - r);
            xy[row * 2] = radius * x;
            xy[row * 2 + 1] = radius * y;
            --row;
        }
        prev = r;
        last = b;
    }
    if (row >= 0) throw std::runtime_error("incomplete projection");
    return xy;
}

void word(int value) {
    putchar((value >> 8) & 255);
    putchar(value & 255);
}
}  // namespace

int main() {
    bh::ComputeRayDeflectionTexture(&deflection);
    bh::ComputeRayInverseRadiusTexture(&inverse);
    fputs("LNS1", stdout);
    word(sectors);
    word(rows);
    for (int image : {1, 0}) {
        for (int i = 0; i <= sectors; ++i) {
            double phi = 2 * pi * i / sectors;
            auto low = projection(image, .105, phi);
            auto high = projection(image, .265, phi);
            for (size_t j = 0; j < low.size(); j += 2) {
                for (float v : {low[j], low[j + 1], high[j], high[j + 1]}) {
                    if (fabs(v) > 30) throw std::runtime_error("out of range");
                    word(lround(v * 1024));
                }
            }
        }
    }
}
