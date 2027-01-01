/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

final class Biquad {
    private final double b0;
    private final double b1;
    private final double b2;
    private final double a1;
    private final double a2;
    private double z1;
    private double z2;

    private Biquad(double b0, double b1, double b2, double a0, double a1, double a2) {
        this.b0 = b0 / a0;
        this.b1 = b1 / a0;
        this.b2 = b2 / a0;
        this.a1 = a1 / a0;
        this.a2 = a2 / a0;
    }

    static Biquad lowPass(double hz, int rate) {
        double w = Math.PI * 2 * hz / (double)rate;
        double cos = Math.cos(w);
        double alpha = Math.sin(w) / Math.sqrt(2.0);
        return new Biquad((1.0 - cos) / 2.0, 1.0 - cos, (1.0 - cos) / 2.0, 1.0 + alpha, -2.0 * cos, 1.0 - alpha);
    }

    static Biquad highPass(double hz, int rate) {
        double w = Math.PI * 2 * hz / (double)rate;
        double cos = Math.cos(w);
        double alpha = Math.sin(w) / Math.sqrt(2.0);
        return new Biquad((1.0 + cos) / 2.0, -(1.0 + cos), (1.0 + cos) / 2.0, 1.0 + alpha, -2.0 * cos, 1.0 - alpha);
    }

    double apply(double x) {
        double y = this.b0 * x + this.z1;
        this.z1 = this.b1 * x - this.a1 * y + this.z2;
        this.z2 = this.b2 * x - this.a2 * y;
        return y;
    }
}

