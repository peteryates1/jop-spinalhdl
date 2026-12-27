/*
 * Copyright (c) 1998, 2021, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.  Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * From JDK 17, for JOP (status item 224, 2026-12-26): the functions after
 * Exp are ported here from the C of its libfdlibm; constants are class
 * constants, and pow is in three methods, for JOP's have 31 local slots.
 */
package java.lang;

/**
 * Port of the "Freely Distributable Math Library", version 5.3, from
 * C to Java.
 *
 * <p>The C version of fdlibm relied on the idiom of pointer aliasing
 * a 64-bit double floating-point value as a two-element array of
 * 32-bit integers and reading and writing the two halves of the
 * double independently. This coding pattern was problematic to C
 * optimizers and not directly expressible in Java. Therefore, rather
 * than a memory level overlay, if portions of a double need to be
 * operated on as integer values, the standard library methods for
 * bitwise floating-point to integer conversion,
 * Double.longBitsToDouble and Double.doubleToRawLongBits, are directly
 * or indirectly used.
 *
 * <p>The C version of fdlibm also took some pains to signal the
 * correct IEEE 754 exceptional conditions divide by zero, invalid,
 * overflow and underflow. For example, overflow would be signaled by
 * {@code huge * huge} where {@code huge} was a large constant that
 * would overflow when squared. Since IEEE floating-point exceptional
 * handling is not supported natively in the JVM, such coding patterns
 * have been omitted from this port. For example, rather than {@code
 * return huge * huge}, this port will use {@code return INFINITY}.
 *
 * <p>Various comparison and arithmetic operations in fdlibm could be
 * done either based on the integer view of a value or directly on the
 * floating-point representation. Which idiom is faster may depend on
 * platform specific factors. However, for code clarity if no other
 * reason, this port will favor expressing the semantics of those
 * operations in terms of floating-point operations when convenient to
 * do so.
 */
class FdLibm {
    // Constants used by multiple algorithms
    private static final double INFINITY = Double.POSITIVE_INFINITY;

    private FdLibm() {
    }

    /**
     * Return the low-order 32 bits of the double argument as an int.
     */
    private static int __LO(double x) {
        long transducer = Double.doubleToRawLongBits(x);
        return (int)transducer;
    }

    /**
     * Return a double with its low-order bits of the second argument
     * and the high-order bits of the first argument..
     */
    private static double __LO(double x, int low) {
        long transX = Double.doubleToRawLongBits(x);
        return Double.longBitsToDouble((transX & 0xFFFF_FFFF_0000_0000L) |
                                       (low    & 0x0000_0000_FFFF_FFFFL));
    }

    /**
     * Return the high-order 32 bits of the double argument as an int.
     */
    private static int __HI(double x) {
        long transducer = Double.doubleToRawLongBits(x);
        return (int)(transducer >> 32);
    }

    /**
     * Return a double with its high-order bits of the second argument
     * and the low-order bits of the first argument..
     */
    private static double __HI(double x, int high) {
        long transX = Double.doubleToRawLongBits(x);
        return Double.longBitsToDouble((transX & 0x0000_0000_FFFF_FFFFL) |
                                       ( ((long)high)) << 32 );
    }

    /**
     * cbrt(x)
     * Return cube root of x
     */
    public static class Cbrt {
        // unsigned
        private static final int B1 = 715094163; /* B1 = (682-0.03306235651)*2**20 */
        private static final int B2 = 696219795; /* B2 = (664-0.03306235651)*2**20 */

        private static final double C =  0x1.15f15f15f15f1p-1; //   19/35   ~= 5.42857142857142815906e-01
        private static final double D = -0x1.691de2532c834p-1; // -864/1225 ~= 7.05306122448979611050e-01
        private static final double E =  0x1.6a0ea0ea0ea0fp0;  //   99/70   ~= 1.41428571428571436819e+00
        private static final double F =  0x1.9b6db6db6db6ep0;  //   45/28   ~= 1.60714285714285720630e+00
        private static final double G =  0x1.6db6db6db6db7p-2; //    5/14   ~= 3.57142857142857150787e-01

        private Cbrt() {
        }

        public static double compute(double x) {
            double  t = 0.0;
            double sign;

            if (x == 0.0 || !Double.isFinite(x))
                return x; // Handles signed zeros properly

            sign = (x < 0.0) ? -1.0:  1.0;

            x = Math.abs(x);   // x <- |x|

            // Rough cbrt to 5 bits
            if (x < 0x1.0p-1022) {     // subnormal number
                t = 0x1.0p54;          // set t= 2**54
                t *= x;
                t = __HI(t, __HI(t)/3 + B2);
            } else {
                int hx = __HI(x);           // high word of x
                t = __HI(t, hx/3 + B1);
            }

            // New cbrt to 23 bits, may be implemented in single precision
            double  r, s, w;
            r = t * t/x;
            s = C + r*t;
            t *= G + F/(s + E + D/s);

            // Chopped to 20 bits and make it larger than cbrt(x)
            t = __LO(t, 0);
            t = __HI(t, __HI(t) + 0x00000001);

            // One step newton iteration to 53 bits with error less than 0.667 ulps
            s = t * t;          // t*t is exact
            r = x / s;
            w = t + t;
            r = (r - t)/(w + r);  // r-s is exact
            t = t + t*r;

            // Restore the original sign bit
            return sign * t;
        }
    }

    /**
     * hypot(x,y)
     *
     * Method :
     *      If (assume round-to-nearest) z = x*x + y*y
     *      has error less than sqrt(2)/2 ulp, than
     *      sqrt(z) has error less than 1 ulp (exercise).
     *
     *      So, compute sqrt(x*x + y*y) with some care as
     *      follows to get the error below 1 ulp:
     *
     *      Assume x > y > 0;
     *      (if possible, set rounding to round-to-nearest)
     *      1. if x > 2y  use
     *              x1*x1 + (y*y + (x2*(x + x1))) for x*x + y*y
     *      where x1 = x with lower 32 bits cleared, x2 = x - x1; else
     *      2. if x <= 2y use
     *              t1*y1 + ((x-y) * (x-y) + (t1*y2 + t2*y))
     *      where t1 = 2x with lower 32 bits cleared, t2 = 2x - t1,
     *      y1= y with lower 32 bits chopped, y2 = y - y1.
     *
     *      NOTE: scaling may be necessary if some argument is too
     *            large or too tiny
     *
     * Special cases:
     *      hypot(x,y) is INF if x or y is +INF or -INF; else
     *      hypot(x,y) is NAN if x or y is NAN.
     *
     * Accuracy:
     *      hypot(x,y) returns sqrt(x^2 + y^2) with error less
     *      than 1 ulp (unit in the last place)
     */
    public static class Hypot {
        public static final double TWO_MINUS_600 = 0x1.0p-600;
        public static final double TWO_PLUS_600  = 0x1.0p+600;

        private Hypot() {
        }

        public static double compute(double x, double y) {
            double a = Math.abs(x);
            double b = Math.abs(y);

            if (!Double.isFinite(a) || !Double.isFinite(b)) {
                if (a == INFINITY || b == INFINITY)
                    return INFINITY;
                else
                    return a + b; // Propagate NaN significand bits
            }

            if (b > a) {
                double tmp = a;
                a = b;
                b = tmp;
            }
            assert a >= b;

            // Doing bitwise conversion after screening for NaN allows
            // the code to not worry about the possibility of
            // "negative" NaN values.

            // Note: the ha and hb variables are the high-order
            // 32-bits of a and b stored as integer values. The ha and
            // hb values are used first for a rough magnitude
            // comparison of a and b and second for simulating higher
            // precision by allowing a and b, respectively, to be
            // decomposed into non-overlapping portions. Both of these
            // uses could be eliminated. The magnitude comparison
            // could be eliminated by extracting and comparing the
            // exponents of a and b or just be performing a
            // floating-point divide.  Splitting a floating-point
            // number into non-overlapping portions can be
            // accomplished by judicious use of multiplies and
            // additions. For details see T. J. Dekker, A Floating-Point
            // Technique for Extending the Available Precision,
            // Numerische Mathematik, vol. 18, 1971, pp.224-242 and
            // subsequent work.

            int ha = __HI(a);        // high word of a
            int hb = __HI(b);        // high word of b

            if ((ha - hb) > 0x3c00000) {
                return a + b;  // x / y > 2**60
            }

            int k = 0;
            if (a > 0x1.00000_ffff_ffffp500) {   // a > ~2**500
                // scale a and b by 2**-600
                ha -= 0x25800000;
                hb -= 0x25800000;
                a = a * TWO_MINUS_600;
                b = b * TWO_MINUS_600;
                k += 600;
            }
            double t1, t2;
            if (b < 0x1.0p-500) {   // b < 2**-500
                if (b < Double.MIN_NORMAL) {      // subnormal b or 0 */
                    if (b == 0.0)
                        return a;
                    t1 = 0x1.0p1022;   // t1 = 2^1022
                    b *= t1;
                    a *= t1;
                    k -= 1022;
                } else {            // scale a and b by 2^600
                    ha += 0x25800000;       // a *= 2^600
                    hb += 0x25800000;       // b *= 2^600
                    a = a * TWO_PLUS_600;
                    b = b * TWO_PLUS_600;
                    k -= 600;
                }
            }
            // medium size a and b
            double w = a - b;
            if (w > b) {
                t1 = 0;
                t1 = __HI(t1, ha);
                t2 = a - t1;
                w  = Math.sqrt(t1*t1 - (b*(-b) - t2 * (a + t1)));
            } else {
                double y1, y2;
                a  = a + a;
                y1 = 0;
                y1 = __HI(y1, hb);
                y2 = b - y1;
                t1 = 0;
                t1 = __HI(t1, ha + 0x00100000);
                t2 = a - t1;
                w  = Math.sqrt(t1*y1 - (w*(-w) - (t1*y2 + t2*b)));
            }
            if (k != 0) {
                return Math.powerOfTwoD(k) * w;
            } else
                return w;
        }
    }

    /**
     * Compute x**y
     *                    n
     * Method:  Let x =  2   * (1+f)
     *      1. Compute and return log2(x) in two pieces:
     *              log2(x) = w1 + w2,
     *         where w1 has 53 - 24 = 29 bit trailing zeros.
     *      2. Perform y*log2(x) = n+y' by simulating multi-precision
     *         arithmetic, where |y'| <= 0.5.
     *      3. Return x**y = 2**n*exp(y'*log2)
     *
     * Special cases:
     *      1.  (anything) ** 0  is 1
     *      2.  (anything) ** 1  is itself
     *      3.  (anything) ** NAN is NAN
     *      4.  NAN ** (anything except 0) is NAN
     *      5.  +-(|x| > 1) **  +INF is +INF
     *      6.  +-(|x| > 1) **  -INF is +0
     *      7.  +-(|x| < 1) **  +INF is +0
     *      8.  +-(|x| < 1) **  -INF is +INF
     *      9.  +-1         ** +-INF is NAN
     *      10. +0 ** (+anything except 0, NAN)               is +0
     *      11. -0 ** (+anything except 0, NAN, odd integer)  is +0
     *      12. +0 ** (-anything except 0, NAN)               is +INF
     *      13. -0 ** (-anything except 0, NAN, odd integer)  is +INF
     *      14. -0 ** (odd integer) = -( +0 ** (odd integer) )
     *      15. +INF ** (+anything except 0,NAN) is +INF
     *      16. +INF ** (-anything except 0,NAN) is +0
     *      17. -INF ** (anything)  = -0 ** (-anything)
     *      18. (-anything) ** (integer) is (-1)**(integer)*(+anything**integer)
     *      19. (-anything except 0 and inf) ** (non-integer) is NAN
     *
     * Accuracy:
     *      pow(x,y) returns x**y nearly rounded. In particular
     *                      pow(integer,integer)
     *      always returns the correct integer provided it is
     *      representable.
     */
    public static class Pow {
        private Pow() {
        }

        private static final double INV_LN2   =  0x1.7154_7652_b82fep0;   //  1.44269504088896338700e+00 = 1/ln2
        private static final double INV_LN2_H =  0x1.715476p0;            //  1.44269502162933349609e+00 = 24 bits of 1/ln2
        private static final double INV_LN2_L =  0x1.4ae0_bf85_ddf44p-26; //  1.92596299112661746887e-08 = 1/ln2 tail
        private static final double CP      =  0x1.ec70_9dc3_a03fdp-1;  //  9.61796693925975554329e-01 = 2/(3ln2)
        private static final double CP_H    =  0x1.ec709ep-1;           //  9.61796700954437255859e-01 = (float)cp
        private static final double CP_L    = -0x1.e2fe_0145_b01f5p-28; // -7.02846165095275826516e-09 = tail of CP_H
        private static final double BP[]    = {1.0,
            1.5};
        private static final double DP_H[]  = {0.0,
            0x1.2b80_34p-1};        // 5.84962487220764160156e-01
        private static final double DP_L[]  = {0.0,
            0x1.cfde_b43c_fd006p-27};// 1.35003920212974897128e-08
        private static final double L1      =  0x1.3333_3333_33303p-1;  //  5.99999999999994648725e-01
        private static final double L2      =  0x1.b6db_6db6_fabffp-2;  //  4.28571428578550184252e-01
        private static final double L3      =  0x1.5555_5518_f264dp-2;  //  3.33333329818377432918e-01
        private static final double L4      =  0x1.1746_0a91_d4101p-2;  //  2.72728123808534006489e-01
        private static final double L5      =  0x1.d864_a93c_9db65p-3;  //  2.30660745775561754067e-01
        private static final double L6      =  0x1.a7e2_84a4_54eefp-3;  //  2.06975017800338417784e-01
        private static final double OVT     =  8.0085662595372944372e-0017; // -(1024-log2(ovfl+.5ulp))
        private static final double P1      =  0x1.5555_5555_5553ep-3;  //  1.66666666666666019037e-01
        private static final double P2      = -0x1.6c16_c16b_ebd93p-9;  // -2.77777777770155933842e-03
        private static final double P3      =  0x1.1566_aaf2_5de2cp-14; //  6.61375632143793436117e-05
        private static final double P4      = -0x1.bbd4_1c5d_26bf1p-20; // -1.65339022054652515390e-06
        private static final double P5      =  0x1.6376_972b_ea4d0p-25; //  4.13813679705723846039e-08
        private static final double LG2     =  0x1.62e4_2fef_a39efp-1;  //  6.93147180559945286227e-01
        private static final double LG2_H   =  0x1.62e43p-1;            //  6.93147182464599609375e-01
        private static final double LG2_L   = -0x1.05c6_10ca_86c39p-29; // -1.90465429995776804525e-09

        public static double compute(final double x, final double y) {
            double z;
            double s, t, u, v, w;
            int n;

            // y == zero: x**0 = 1
            if (y == 0.0)
                return 1.0;

            // +/-NaN return x + y to propagate NaN significands
            if (Double.isNaN(x) || Double.isNaN(y))
                return x + y;

            final double y_abs = Math.abs(y);
            double x_abs   = Math.abs(x);
            // Special values of y
            if (y == 2.0) {
                return x * x;
            } else if (y == 0.5) {
                if (x >= -Double.MAX_VALUE) // Handle x == -infinity later
                    return Math.sqrt(x + 0.0); // Add 0.0 to properly handle x == -0.0
            } else if (y_abs == 1.0) {        // y is  +/-1
                return (y == 1.0) ? x : 1.0 / x;
            } else if (y_abs == INFINITY) {       // y is +/-infinity
                if (x_abs == 1.0)
                    return  y - y;         // inf**+/-1 is NaN
                else if (x_abs > 1.0) // (|x| > 1)**+/-inf = inf, 0
                    return (y >= 0) ? y : 0.0;
                else                       // (|x| < 1)**-/+inf = inf, 0
                    return (y < 0) ? -y : 0.0;
            }

            final int hx = __HI(x);
            int ix = hx & 0x7fffffff;

            /*
             * When x < 0, determine if y is an odd integer:
             * y_is_int = 0       ... y is not an integer
             * y_is_int = 1       ... y is an odd int
             * y_is_int = 2       ... y is an even int
             */
            int y_is_int  = 0;
            if (hx < 0) {
                if (y_abs >= 0x1.0p53)   // |y| >= 2^53 = 9.007199254740992E15
                    y_is_int = 2; // y is an even integer since ulp(2^53) = 2.0
                else if (y_abs >= 1.0) { // |y| >= 1.0
                    long y_abs_as_long = (long) y_abs;
                    if ( ((double) y_abs_as_long) == y_abs) {
                        y_is_int = 2 -  (int)(y_abs_as_long & 0x1L);
                    }
                }
            }

            // Special value of x
            if (x_abs == 0.0 ||
                x_abs == INFINITY ||
                x_abs == 1.0) {
                z = x_abs;                 // x is +/-0, +/-inf, +/-1
                if (y < 0.0)
                    z = 1.0/z;     // z = (1/|x|)
                if (hx < 0) {
                    if (((ix - 0x3ff00000) | y_is_int) == 0) {
                        z = (z-z)/(z-z); // (-1)**non-int is NaN
                    } else if (y_is_int == 1)
                        z = -1.0 * z;             // (x < 0)**odd = -(|x|**odd)
                }
                return z;
            }

            n = (hx >> 31) + 1;

            // (x < 0)**(non-int) is NaN
            if ((n | y_is_int) == 0)
                return (x-x)/(x-x);

            s = 1.0; // s (sign of result -ve**odd) = -1 else = 1
            if ( (n | (y_is_int - 1)) == 0)
                s = -1.0; // (-ve)**(odd int)

            double t1, t2;
            // |y| is huge
            if (y_abs > 0x1.00000_ffff_ffffp31) { // if |y| > ~2**31

                // Over/underflow if x is not close to one
                if (x_abs < 0x1.fffff_0000_0000p-1) // |x| < ~0.9999995231628418
                    return (y < 0.0) ? s * INFINITY : s * 0.0;
                if (x_abs > 0x1.00000_ffff_ffffp0)         // |x| > ~1.0
                    return (y > 0.0) ? s * INFINITY : s * 0.0;
                /*
                 * now |1-x| is tiny <= 2**-20, sufficient to compute
                 * log(x) by x - x^2/2 + x^3/3 - x^4/4
                 */
                t = x_abs - 1.0;        // t has 20 trailing zeros
                w = (t * t) * (0.5 - t * (0.3333333333333333333333 - t * 0.25));
                u = INV_LN2_H * t;      // INV_LN2_H has 21 sig. bits
                v =  t * INV_LN2_L - w * INV_LN2;
                t1 = u + v;
                t1 =__LO(t1, 0);
                t2 = v - (t1 - u);
            } else {

                double[] log = new double[2];
                log2(x_abs, ix, log);
                t1 = log[0];
                t2 = log[1];
            }

            return power(y, t1, t2, s);
        }

        /** log2 of x_abs, whose high word is ix, in two parts. */
        private static void log2(double x_abs, int ix, double[] log) {
            double p_h, r, t, t1, u, v;
            int j, k, n;
            double z_h, z_l, ss, s2, s_h, s_l, t_h, t_l;
            n = 0;
            // Take care of subnormal numbers
            if (ix < 0x00100000) {
                x_abs *= 0x1.0p53; // 2^53 = 9007199254740992.0
                n -= 53;
                ix = __HI(x_abs);
            }
            n  += ((ix) >> 20) - 0x3ff;
            j  = ix & 0x000fffff;
            // Determine interval
            ix = j | 0x3ff00000;          // Normalize ix
            if (j <= 0x3988E)
                k = 0;         // |x| <sqrt(3/2)
            else if (j < 0xBB67A)
                k = 1;         // |x| <sqrt(3)
            else {
                k = 0;
                n += 1;
                ix -= 0x00100000;
            }
            x_abs = __HI(x_abs, ix);

            // Compute ss = s_h + s_l = (x-1)/(x+1) or (x-1.5)/(x+1.5)


            // Poly coefs for (3/2)*(log(x)-2s-2/3*s**3
            u = x_abs - BP[k];               // BP[0]=1.0, BP[1]=1.5
            v = 1.0 / (x_abs + BP[k]);
            ss = u * v;
            s_h = ss;
            s_h = __LO(s_h, 0);
            // t_h=x_abs + BP[k] High
            t_h = 0.0;
            t_h = __HI(t_h, ((ix >> 1) | 0x20000000) + 0x00080000 + (k << 18) );
            t_l = x_abs - (t_h - BP[k]);
            s_l = v * ((u - s_h * t_h) - s_h * t_l);
            // Compute log(x_abs)
            s2 = ss * ss;
            r = s2 * s2* (L1 + s2 * (L2 + s2 * (L3 + s2 * (L4 + s2 * (L5 + s2 * L6)))));
            r += s_l * (s_h + ss);
            s2  = s_h * s_h;
            t_h = 3.0 + s2 + r;
            t_h = __LO(t_h, 0);
            t_l = r - ((t_h - 3.0) - s2);
            // u+v = ss*(1+...)
            u = s_h * t_h;
            v = s_l * t_h + t_l * ss;
            // 2/(3log2)*(ss + ...)
            p_h = u + v;
            p_h = __LO(p_h, 0);
            r = v - (p_h - u);            // p_l, in r's slot: JOP has 31
            z_h = CP_H * p_h;             // CP_H + CP_L = 2/(3*log2)
            z_l = CP_L * p_h + r * CP + DP_L[k];
            // log2(x_abs) = (ss + ..)*2/(3*log2) = n + DP_H + z_h + z_l
            t = (double)n;
            t1 = (((z_h + z_l) + DP_H[k]) + t);
            t1 = __LO(t1, 0);
            log[0] = t1;
            log[1] = z_l - (((t1 - t) - DP_H[k]) - z_h);
        }

        /** s * 2**(y * (t1 + t2)). */
        private static double power(double y, double t1, double t2, double s) {
            double p_h, p_l, r, t, u, v, w, z;
            int i, j, k, n;
            // Split up y into (y1 + y2) and compute (y1 + y2) * (t1 + t2)
            double y1  = y;
            y1 = __LO(y1, 0);
            p_l = (y - y1) * t1 + y * t2;
            p_h = y1 * t1;
            z = p_l + p_h;
            j = __HI(z);
            i = __LO(z);
            if (j >= 0x40900000) {                           // z >= 1024
                if (((j - 0x40900000) | i)!=0)               // if z > 1024
                    return s * INFINITY;                     // Overflow
                else {
                    if (p_l + OVT > z - p_h)
                        return s * INFINITY;   // Overflow
                }
            } else if ((j & 0x7fffffff) >= 0x4090cc00 ) {        // z <= -1075
                if (((j - 0xc090cc00) | i)!=0)           // z < -1075
                    return s * 0.0;           // Underflow
                else {
                    if (p_l <= z - p_h)
                        return s * 0.0;      // Underflow
                }
            }
            /*
             * Compute 2**(p_h+p_l)
             */
            // Poly coefs for (3/2)*(log(x)-2s-2/3*s**3
            i = j & 0x7fffffff;
            k = (i >> 20) - 0x3ff;
            n = 0;
            if (i > 0x3fe00000) {              // if |z| > 0.5, set n = [z + 0.5]
                n = j + (0x00100000 >> (k + 1));
                k = ((n & 0x7fffffff) >> 20) - 0x3ff;     // new k for n
                t = 0.0;
                t = __HI(t, (n & ~(0x000fffff >> k)) );
                n = ((n & 0x000fffff) | 0x00100000) >> (20 - k);
                if (j < 0)
                    n = -n;
                p_h -= t;
            }
            t = p_l + p_h;
            t = __LO(t, 0);
            u = t * LG2_H;
            v = (p_l - (t - p_h)) * LG2 + t * LG2_L;
            z = u + v;
            w = v - (z - u);
            t  = z * z;
            t1  = z - t * (P1 + t * (P2 + t * (P3 + t * (P4 + t * P5))));
            r  = (z * t1)/(t1 - 2.0) - (w + z * w);
            z  = 1.0 - (r - z);
            j  = __HI(z);
            j += (n << 20);
            if ((j >> 20) <= 0)
                z = Math.scalb(z, n); // subnormal output
            else {
                int z_hi = __HI(z);
                z_hi += (n << 20);
                z = __HI(z, z_hi);
            }
            return s * z;
        }
    }

    /**
     * Returns the exponential of x.
     *
     * Method
     *   1. Argument reduction:
     *      Reduce x to an r so that |r| <= 0.5*ln2 ~ 0.34658.
     *      Given x, find r and integer k such that
     *
     *               x = k*ln2 + r,  |r| <= 0.5*ln2.
     *
     *      Here r will be represented as r = hi-lo for better
     *      accuracy.
     *
     *   2. Approximation of exp(r) by a special rational function on
     *      the interval [0,0.34658]:
     *      Write
     *          R(r**2) = r*(exp(r)+1)/(exp(r)-1) = 2 + r*r/6 - r**4/360 + ...
     *      We use a special Reme algorithm on [0,0.34658] to generate
     *      a polynomial of degree 5 to approximate R. The maximum error
     *      of this polynomial approximation is bounded by 2**-59. In
     *      other words,
     *          R(z) ~ 2.0 + P1*z + P2*z**2 + P3*z**3 + P4*z**4 + P5*z**5
     *      (where z=r*r, and the values of P1 to P5 are listed below)
     *      and
     *          |                  5          |     -59
     *          | 2.0+P1*z+...+P5*z   -  R(z) | <= 2
     *          |                             |
     *      The computation of exp(r) thus becomes
     *                             2*r
     *              exp(r) = 1 + -------
     *                            R - r
     *                                 r*R1(r)
     *                     = 1 + r + ----------- (for better accuracy)
     *                                2 - R1(r)
     *      where
     *                               2       4             10
     *              R1(r) = r - (P1*r  + P2*r  + ... + P5*r   ).
     *
     *   3. Scale back to obtain exp(x):
     *      From step 1, we have
     *         exp(x) = 2^k * exp(r)
     *
     * Special cases:
     *      exp(INF) is INF, exp(NaN) is NaN;
     *      exp(-INF) is 0, and
     *      for finite argument, only exp(0)=1 is exact.
     *
     * Accuracy:
     *      according to an error analysis, the error is always less than
     *      1 ulp (unit in the last place).
     *
     * Misc. info.
     *      For IEEE double
     *          if x >  7.09782712893383973096e+02 then exp(x) overflow
     *          if x < -7.45133219101941108420e+02 then exp(x) underflow
     *
     * Constants:
     * The hexadecimal values are the intended ones for the following
     * constants. The decimal values may be used, provided that the
     * compiler will convert from decimal to binary accurately enough
     * to produce the hexadecimal values shown.
     */
    static class Exp {
        private static final double one     = 1.0;
        private static final double[] half = {0.5, -0.5,};
        private static final double huge    = 1.0e+300;
        private static final double twom1000=     0x1.0p-1000;             //  9.33263618503218878990e-302 = 2^-1000
        private static final double o_threshold=  0x1.62e42fefa39efp9;     //  7.09782712893383973096e+02
        private static final double u_threshold= -0x1.74910d52d3051p9;     // -7.45133219101941108420e+02;
        private static final double[] ln2HI   ={  0x1.62e42feep-1,         //  6.93147180369123816490e-01
                                                 -0x1.62e42feep-1};        // -6.93147180369123816490e-01
        private static final double[] ln2LO   ={  0x1.a39ef35793c76p-33,   //  1.90821492927058770002e-10
                                                 -0x1.a39ef35793c76p-33};  // -1.90821492927058770002e-10
        private static final double invln2 =      0x1.71547652b82fep0;     //  1.44269504088896338700e+00

        private static final double P1   =  0x1.555555555553ep-3;  //  1.66666666666666019037e-01
        private static final double P2   = -0x1.6c16c16bebd93p-9;  // -2.77777777770155933842e-03
        private static final double P3   =  0x1.1566aaf25de2cp-14; //  6.61375632143793436117e-05
        private static final double P4   = -0x1.bbd41c5d26bf1p-20; // -1.65339022054652515390e-06
        private static final double P5   =  0x1.6376972bea4d0p-25; //  4.13813679705723846039e-08

        private Exp() {
        }

        public static double compute(double x) {
            double y;
            double hi = 0.0;
            double lo = 0.0;
            double c;
            double t;
            int k = 0;
            int xsb;
            /*unsigned*/ int hx;

            hx  = __HI(x);  /* high word of x */
            xsb = (hx >> 31) & 1;               /* sign bit of x */
            hx &= 0x7fffffff;               /* high word of |x| */

            /* filter out non-finite argument */
            if (hx >= 0x40862E42) {                  /* if |x| >= 709.78... */
                if (hx >= 0x7ff00000) {
                    if (((hx & 0xfffff) | __LO(x)) != 0)
                        return x + x;                /* NaN */
                    else
                        return (xsb == 0) ? x : 0.0;    /* exp(+-inf) = {inf, 0} */
                }
                if (x > o_threshold)
                    return huge * huge; /* overflow */
                if (x < u_threshold) // unsigned compare needed here?
                    return twom1000 * twom1000; /* underflow */
            }

            /* argument reduction */
            if (hx > 0x3fd62e42) {           /* if  |x| > 0.5 ln2 */
                if(hx < 0x3FF0A2B2) {       /* and |x| < 1.5 ln2 */
                    hi = x - ln2HI[xsb];
                    lo=ln2LO[xsb];
                    k = 1 - xsb - xsb;
                } else {
                    k  = (int)(invln2 * x + half[xsb]);
                    t  = k;
                    hi = x - t*ln2HI[0];    /* t*ln2HI is exact here */
                    lo = t*ln2LO[0];
                }
                x  = hi - lo;
            } else if (hx < 0x3e300000)  {     /* when |x|<2**-28 */
                if (huge + x > one)
                    return one + x; /* trigger inexact */
            } else {
                k = 0;
            }

            /* x is now in primary range */
            t  = x * x;
            c  = x - t*(P1 + t*(P2 + t*(P3 + t*(P4 + t*P5))));
            if (k == 0)
                return one - ((x*c)/(c - 2.0) - x);
            else
                y = one - ((lo - (x*c)/(2.0 - c)) - hi);

            if(k >= -1021) {
                y = __HI(y, __HI(y) + (k << 20)); /* add k to y's exponent */
                return y;
            } else {
                y = __HI(y, __HI(y) + ((k + 1000) << 20)); /* add k to y's exponent */
                return y * twom1000;
            }
        }
    }

    // The functions from here on are C in JDK 17 (libfdlibm), ported to Java for JOP in
    // the style of the four above (status item 224). Each has its file's constants, and
    // its method, in that file's words where it can be.

    private static final double HUGE = 1.0e+300;
    private static final double TINY = 1.0e-300;
    private static final double TWO54 = 0x1.0p54;

    /** e_sqrt.c: bit by bit, with one long where C has two ints. Correctly rounded. */
    static class Sqrt {
        private Sqrt() {
        }

        static double compute(double x) {
            long ix = Double.doubleToRawLongBits(x);
            if ((ix & 0x7ff0_0000_0000_0000L) == 0x7ff0_0000_0000_0000L)
                return x * x + x;                   // sqrt(NaN) = NaN, sqrt(+inf) = +inf, sqrt(-inf) = NaN
            if ((ix & 0x7fff_ffff_ffff_ffffL) == 0L) return x;      // sqrt(+-0) = +-0
            if (ix < 0) return (x - x) / (x - x);
            // normalize x
            int m = (int) (ix >> 52);
            if (m == 0) {                           // subnormal x
                while ((ix & 0x0010_0000_0000_0000L) == 0L) {
                    ix <<= 1;
                    m--;
                }
                m++;
            }
            m -= 1023;                              // unbias exponent
            ix = (ix & 0x000f_ffff_ffff_ffffL) | 0x0010_0000_0000_0000L;
            if ((m & 1) != 0) ix <<= 1;             // odd m, double x to make it even
            m >>= 1;                                // m = [m/2]
            // generate sqrt(x) bit by bit
            ix <<= 1;
            long q = 0, s = 0, r = 0x0020_0000_0000_0000L;
            while (r != 0) {
                long t = s + r;
                if (t <= ix) {
                    s = t + r;
                    ix -= t;
                    q += r;
                }
                ix <<= 1;
                r >>= 1;
            }
            if (ix != 0) q += q & 1;                // inexact: to nearest, by the bit too many
            return Double.longBitsToDouble((q >> 1) + 0x3fe0_0000_0000_0000L + ((long) m << 52));
        }
    }

    private static final double S1 = -1.66666666666666324348e-01, S2 = 8.33333333332248946124e-03,
        S3 = -1.98412698298579493134e-04, S4 = 2.75573137070700676789e-06,
        S5 = -2.50507602534068634195e-08, S6 = 1.58969099521155010221e-10;

    /** k_sin.c: sin on [-pi/4, pi/4] of x + y, where y is the tail of x, if iy is not 0. */
    private static double kernelSin(double x, double y, int iy) {
        if ((__HI(x) & 0x7fffffff) < 0x3e400000 && (int) x == 0) return x;      // |x| < 2**-27
        double z = x * x;
        double v = z * x;
        double r = S2 + z * (S3 + z * (S4 + z * (S5 + z * S6)));
        if (iy == 0) return x + v * (S1 + z * r);
        return x - ((z * (0.5 * y - v * r) - y) - v * S1);
    }

    private static final double C1 = 4.16666666666666019037e-02, C2 = -1.38888888888741095749e-03,
        C3 = 2.48015872894767294178e-05, C4 = -2.75573143513906633035e-07,
        C5 = 2.08757232129817482790e-09, C6 = -1.13596475577881948265e-11;

    /** k_cos.c: cos on [-pi/4, pi/4] of x + y, where y is the tail of x. */
    private static double kernelCos(double x, double y) {
        int ix = __HI(x) & 0x7fffffff;
        if (ix < 0x3e400000 && (int) x == 0) return 1.0;                        // |x| < 2**-27
        double z = x * x;
        double r = z * (C1 + z * (C2 + z * (C3 + z * (C4 + z * (C5 + z * C6)))));
        if (ix < 0x3FD33333) return 1.0 - (0.5 * z - (z * r - x * y));          // |x| < 0.3
        double qx = ix > 0x3fe90000 ? 0.28125 : __HI(0.0, ix - 0x00200000);     // x > 0.78125; else x/4
        double hz = 0.5 * z - qx;
        double a = 1.0 - qx;
        return a - (hz - (z * r - x * y));
    }

    /** k_tan.c: tan on [-pi/4, pi/4] of x + y if iy is 1, -1/tan if it is -1. */
    static class KernelTan {
        private KernelTan() {
        }

        private static final double
            pio4   = 7.85398163397448278999e-01,
            pio4lo = 3.06161699786838301793e-17;
        private static final double[] T = {
             3.33333333333334091986e-01, 1.33333333333201242699e-01,
             5.39682539762260521377e-02, 2.18694882948595424599e-02,
             8.86323982359930005737e-03, 3.59207910759131235356e-03,
             1.45620945432529025516e-03, 5.88041240820264096874e-04,
             2.46463134818469906812e-04, 7.81794442939557092300e-05,
             7.14072491382608190305e-05, -1.85586374855275456654e-05,
             2.59073051863633712884e-05
        };

        static double compute(double x, double y, int iy) {
            double z, r, v, w, s, a, t;
            int hx = __HI(x);
            int ix = hx & 0x7fffffff;
            if (ix < 0x3e300000 && (int) x == 0) {                              // |x| < 2**-28
                if (((ix | __LO(x)) | (iy + 1)) == 0) return 1.0 / Math.abs(x);
                if (iy == 1) return x;
                // compute -1 / (x+y) carefully
                w = x + y;
                z = __LO(w, 0);
                v = y - (z - x);
                a = -1.0 / w;
                t = __LO(a, 0);
                s = 1.0 + t * z;
                return t + a * (s + t * v);
            }
            if (ix >= 0x3FE59428) {                                             // |x| >= 0.6744
                if (hx < 0) {
                    x = -x;
                    y = -y;
                }
                z = pio4 - x;
                w = pio4lo - y;
                x = z + w;
                y = 0.0;
            }
            z = x * x;
            w = z * z;
            // Break x^5*(T[1]+x^2*T[2]+...) into the odd and the even terms.
            r = T[1] + w * (T[3] + w * (T[5] + w * (T[7] + w * (T[9] + w * T[11]))));
            v = z * (T[2] + w * (T[4] + w * (T[6] + w * (T[8] + w * (T[10] + w * T[12])))));
            s = z * x;
            r = y + z * (s * (r + v) + y);
            r += T[0] * s;
            w = x + r;
            if (ix >= 0x3FE59428) {
                v = (double) iy;
                return (double) (1 - ((hx >> 30) & 2)) * (v - 2.0 * (x - (w * w / (w + v) - r)));
            }
            if (iy == 1) return w;
            // compute -1.0 / (x+r) accurately
            z = __LO(w, 0);
            v = r - (z - x);
            a = -1.0 / w;
            t = __LO(a, 0);
            s = 1.0 + t * z;
            return t + a * (s + t * v);
        }
    }

    /** e_rem_pio2.c: y = the remainder of x by pi/2, in two parts; returns the quotient's
     *  last bits. */
    static class RemPio2 {
        private RemPio2() {
        }

        // 2/pi, in pieces of 24 bits
        private static final int[] TWO_OVER_PI = {
            0xA2F983, 0x6E4E44, 0x1529FC, 0x2757D1, 0xF534DD, 0xC0DB62,
            0x95993C, 0x439041, 0xFE5163, 0xABDEBB, 0xC561B7, 0x246E3A,
            0x424DD2, 0xE00649, 0x2EEA09, 0xD1921C, 0xFE1DEB, 0x1CB129,
            0xA73EE8, 0x8235F5, 0x2EBB44, 0x84E99C, 0x7026B4, 0x5F7E41,
            0x3991D6, 0x398353, 0x39F49C, 0x845F8B, 0xBDF928, 0x3B1FF8,
            0x97FFDE, 0x05980F, 0xEF2F11, 0x8B5A0A, 0x6D1F6D, 0x367ECF,
            0x27CB09, 0xB74F46, 0x3F669E, 0x5FEA2D, 0x7527BA, 0xC7EBE5,
            0xF17B3D, 0x0739F7, 0x8A5292, 0xEA6BFB, 0x5FB11F, 0x8D5D08,
            0x560330, 0x46FC7B, 0x6BABF0, 0xCFBC20, 0x9AF436, 0x1DA9E3,
            0x91615E, 0xE61B08, 0x659985, 0x5F14A0, 0x68408D, 0xFFD880,
            0x4D7327, 0x310606, 0x1556CA, 0x73A8C9, 0x60E27B, 0xC08C6B
        };

        // the high words of n*pi/2, n = 1..32
        private static final int[] NPIO2_HW = {
            0x3FF921FB, 0x400921FB, 0x4012D97C, 0x401921FB, 0x401F6A7A, 0x4022D97C,
            0x4025FDBB, 0x402921FB, 0x402C463A, 0x402F6A7A, 0x4031475C, 0x4032D97C,
            0x40346B9C, 0x4035FDBB, 0x40378FDB, 0x403921FB, 0x403AB41B, 0x403C463A,
            0x403DD85A, 0x403F6A7A, 0x40407E4C, 0x4041475C, 0x4042106C, 0x4042D97C,
            0x4043A28C, 0x40446B9C, 0x404534AC, 0x4045FDBB, 0x4046C6CB, 0x40478FDB,
            0x404858EB, 0x404921FB
        };

        private static final double
            two24   = 0x1.0p24,
            invpio2 = 6.36619772367581382433e-01,     // 53 bits of 2/pi
            pio2_1  = 1.57079632673412561417e+00,     // the first 33 bits of pi/2
            pio2_1t = 6.07710050650619224932e-11,     // pi/2 - pio2_1
            pio2_2  = 6.07710050630396597660e-11,     // the second 33 bits
            pio2_2t = 2.02226624879595063154e-21,     // pi/2 - (pio2_1 + pio2_2)
            pio2_3  = 2.02226624871116645580e-21,     // the third 33 bits
            pio2_3t = 8.47842766036889956997e-32;     // pi/2 - (pio2_1 + pio2_2 + pio2_3)

        static int compute(double x, double[] y) {
            double z, w, t, r, fn;
            int n;
            int hx = __HI(x);
            int ix = hx & 0x7fffffff;
            if (ix <= 0x3fe921fb) {                 // |x| ~<= pi/4: no need for reduction
                y[0] = x;
                y[1] = 0;
                return 0;
            }
            if (ix < 0x4002d97c) {                  // |x| < 3pi/4, special case with n = +-1
                if (hx > 0) {
                    z = x - pio2_1;
                    if (ix != 0x3ff921fb) {         // 33+53 bits of pi are good enough
                        y[0] = z - pio2_1t;
                        y[1] = (z - y[0]) - pio2_1t;
                    } else {                        // near pi/2, use 33+33+53 bits
                        z -= pio2_2;
                        y[0] = z - pio2_2t;
                        y[1] = (z - y[0]) - pio2_2t;
                    }
                    return 1;
                }
                z = x + pio2_1;
                if (ix != 0x3ff921fb) {
                    y[0] = z + pio2_1t;
                    y[1] = (z - y[0]) + pio2_1t;
                } else {
                    z += pio2_2;
                    y[0] = z + pio2_2t;
                    y[1] = (z - y[0]) + pio2_2t;
                }
                return -1;
            }
            if (ix <= 0x413921fb) {                 // |x| ~<= 2^19*(pi/2), medium size
                t = Math.abs(x);
                n = (int) (t * invpio2 + 0.5);
                fn = (double) n;
                r = t - fn * pio2_1;
                w = fn * pio2_1t;                   // 1st round, good to 85 bits
                y[0] = r - w;
                if (n >= 32 || ix == NPIO2_HW[n - 1]) {
                    int j = ix >> 20;
                    int i = j - ((__HI(y[0]) >> 20) & 0x7ff);
                    if (i > 16) {                   // 2nd iteration needed, good to 118
                        t = r;
                        w = fn * pio2_2;
                        r = t - w;
                        w = fn * pio2_2t - ((t - r) - w);
                        y[0] = r - w;
                        i = j - ((__HI(y[0]) >> 20) & 0x7ff);
                        if (i > 49) {               // 3rd iteration needed, 151 bits, all cases
                            t = r;
                            w = fn * pio2_3;
                            r = t - w;
                            w = fn * pio2_3t - ((t - r) - w);
                            y[0] = r - w;
                        }
                    }
                }
                y[1] = (r - y[0]) - w;
                if (hx >= 0) return n;
                y[0] = -y[0];
                y[1] = -y[1];
                return -n;
            }
            if (ix >= 0x7ff00000) {                 // x is inf or NaN
                y[0] = y[1] = x - x;
                return 0;
            }
            // all other (large) arguments: z = scalbn(|x|, -ilogb(x)+23)
            double[] tx = new double[3];
            int e0 = (ix >> 20) - 1046;
            z = __HI(x, ix - (e0 << 20));
            for (int i = 0; i < 2; i++) {
                tx[i] = (double) (int) z;
                z = (z - tx[i]) * two24;
            }
            tx[2] = z;
            int nx = 3;
            while (tx[nx - 1] == 0.0) nx--;         // skip zero terms
            n = kernel(tx, y, e0, nx);
            if (hx >= 0) return n;
            y[0] = -y[0];
            y[1] = -y[1];
            return -n;
        }

        // pi/2, in pieces of 24 bits
        private static final double[] PIo2 = {
            1.57079625129699707031e+00, 7.54978941586159635335e-08,
            5.39030252995776476554e-15, 3.28200341580791294123e-22,
            1.27065575308067607349e-29, 1.22933308981111328932e-36,
            2.73370053816464559624e-44, 2.16741683877804819444e-51
        };
        private static final double twon24 = 0x1.0p-24;

        /** k_rem_pio2.c, for a result of 53 bits and its tail (its prec 2). */
        private static int kernel(double[] x, double[] y, int e0, int nx) {
            int[] iq = new int[20];
            double[] f = new double[20], fq = new double[20], q = new double[20];
            double z, fw;
            int n, ih, i, j, k;
            final int jk = 4, jp = jk;              // the terms of ipio2 and of PIo2 to begin with
            // jx, jv, q0: q0 < 3 is wanted
            int jx = nx - 1;
            int jv = (e0 - 3) / 24;
            if (jv < 0) jv = 0;
            int q0 = e0 - 24 * (jv + 1);
            // set up f[0] to f[jx+jk] where f[jx+jk] = ipio2[jv+jk]
            j = jv - jx;
            for (i = 0; i <= jx + jk; i++, j++) f[i] = j < 0 ? 0.0 : (double) TWO_OVER_PI[j];
            // compute q[0], q[1], ... q[jk]
            for (i = 0; i <= jk; i++) q[i] = product(x, f, jx, i);
            int jz = jk;
            for (;;) {
                // distill q[] into iq[] reversingly
                z = q[jz];
                for (i = 0, j = jz; j > 0; i++, j--) {
                    fw = (double) (int) (twon24 * z);
                    iq[i] = (int) (z - two24 * fw);
                    z = q[j - 1] + fw;
                }
                // compute n
                z = Math.scalb(z, q0);              // actual value of z
                z -= 8.0 * Math.floor(z * 0.125);   // trim off integer >= 8
                n = (int) z;
                z -= (double) n;
                ih = 0;
                if (q0 > 0) {                       // need iq[jz-1] to determine n
                    i = iq[jz - 1] >> (24 - q0);
                    n += i;
                    iq[jz - 1] -= i << (24 - q0);
                    ih = iq[jz - 1] >> (23 - q0);
                } else if (q0 == 0) {
                    ih = iq[jz - 1] >> 23;
                } else if (z >= 0.5) {
                    ih = 2;
                }
                if (ih > 0) {                       // q > 0.5
                    n += 1;
                    int carry = 0;
                    for (i = 0; i < jz; i++) {      // compute 1-q
                        j = iq[i];
                        if (carry == 0) {
                            if (j != 0) {
                                carry = 1;
                                iq[i] = 0x1000000 - j;
                            }
                        } else {
                            iq[i] = 0xffffff - j;
                        }
                    }
                    if (q0 == 1) iq[jz - 1] &= 0x7fffff;        // rare case: chance is 1 in 12
                    else if (q0 == 2) iq[jz - 1] &= 0x3fffff;
                    if (ih == 2) {
                        z = 1.0 - z;
                        if (carry != 0) z -= Math.scalb(1.0, q0);
                    }
                }
                // check if recomputation is needed
                if (z != 0.0) break;
                j = 0;
                for (i = jz - 1; i >= jk; i--) j |= iq[i];
                if (j != 0) break;
                for (k = 1; iq[jk - k] == 0; k++) ;             // k = number of terms needed
                for (i = jz + 1; i <= jz + k; i++) {            // add q[jz+1] to q[jz+k]
                    f[jx + i] = (double) TWO_OVER_PI[jv + i];
                    q[i] = product(x, f, jx, i);
                }
                jz += k;
            }
            // chop off zero terms
            if (z == 0.0) {
                jz -= 1;
                q0 -= 24;
                while (iq[jz] == 0) {
                    jz--;
                    q0 -= 24;
                }
            } else {                                // break z into 24-bit if necessary
                z = Math.scalb(z, -q0);
                if (z >= two24) {
                    fw = (double) (int) (twon24 * z);
                    iq[jz] = (int) (z - two24 * fw);
                    jz += 1;
                    q0 += 24;
                    iq[jz] = (int) fw;
                } else {
                    iq[jz] = (int) z;
                }
            }
            // convert integer "bit" chunk to floating-point value
            fw = Math.scalb(1.0, q0);
            for (i = jz; i >= 0; i--) {
                q[i] = fw * (double) iq[i];
                fw *= twon24;
            }
            // compute PIo2[0,...,jp]*q[jz,...,0]
            for (i = jz; i >= 0; i--) {
                fw = 0.0;
                for (k = 0; k <= jp && k <= jz - i; k++) fw += PIo2[k] * q[i + k];
                fq[jz - i] = fw;
            }
            // compress fq[] into y[]
            fw = 0.0;
            for (i = jz; i >= 0; i--) fw += fq[i];
            y[0] = ih == 0 ? fw : -fw;
            fw = fq[0] - fw;
            for (i = 1; i <= jz; i++) fw += fq[i];
            y[1] = ih == 0 ? fw : -fw;
            return n & 7;
        }

        private static double product(double[] x, double[] f, int jx, int i) {
            double fw = 0.0;
            for (int j = 0; j <= jx; j++) fw += x[j] * f[jx + i - j];
            return fw;
        }
    }

    /** s_sin.c */
    static double sin(double x) {
        int ix = __HI(x) & 0x7fffffff;
        if (ix <= 0x3fe921fb) return kernelSin(x, 0.0, 0);
        if (ix >= 0x7ff00000) return x - x;         // sin(Inf or NaN) is NaN
        double[] y = new double[2];
        switch (RemPio2.compute(x, y) & 3) {
            case 0:  return  kernelSin(y[0], y[1], 1);
            case 1:  return  kernelCos(y[0], y[1]);
            case 2:  return -kernelSin(y[0], y[1], 1);
            default: return -kernelCos(y[0], y[1]);
        }
    }

    /** s_cos.c */
    static double cos(double x) {
        int ix = __HI(x) & 0x7fffffff;
        if (ix <= 0x3fe921fb) return kernelCos(x, 0.0);
        if (ix >= 0x7ff00000) return x - x;
        double[] y = new double[2];
        switch (RemPio2.compute(x, y) & 3) {
            case 0:  return  kernelCos(y[0], y[1]);
            case 1:  return -kernelSin(y[0], y[1], 1);
            case 2:  return -kernelCos(y[0], y[1]);
            default: return  kernelSin(y[0], y[1], 1);
        }
    }

    /** s_tan.c */
    static double tan(double x) {
        int ix = __HI(x) & 0x7fffffff;
        if (ix <= 0x3fe921fb) return KernelTan.compute(x, 0.0, 1);
        if (ix >= 0x7ff00000) return x - x;
        double[] y = new double[2];
        int n = RemPio2.compute(x, y);
        return KernelTan.compute(y[0], y[1], 1 - ((n & 1) << 1));       // 1 if n is even, -1 if odd
    }

    private static final double PIO2_HI = 1.57079632679489655800e+00;
    private static final double PIO2_LO = 6.12323399573676603587e-17;

    private static final double pS0 = 1.66666666666666657415e-01, pS1 = -3.25565818622400915405e-01,
        pS2 = 2.01212532134862925881e-01, pS3 = -4.00555345006794114027e-02,
        pS4 = 7.91534994289814532176e-04, pS5 = 3.47933107596021167570e-05,
        qS1 = -2.40339491173441421878e+00, qS2 = 2.02094576023350569471e+00,
        qS3 = -6.88283971605453293030e-01, qS4 = 7.70381505559019352791e-02;

    /** R(t) of e_asin.c and e_acos.c. */
    private static double asinR(double t) {
        double p = t * (pS0 + t * (pS1 + t * (pS2 + t * (pS3 + t * (pS4 + t * pS5)))));
        double q = 1.0 + t * (qS1 + t * (qS2 + t * (qS3 + t * qS4)));
        return p / q;
    }

    private static final double pio4_hi = 7.85398163397448278999e-01;

    /** e_asin.c */
    static double asin(double x) {
        int hx = __HI(x);
        int ix = hx & 0x7fffffff;
        if (ix >= 0x3ff00000) {                     // |x| >= 1
            if (((ix - 0x3ff00000) | __LO(x)) == 0) return x * PIO2_HI + x * PIO2_LO;
            return (x - x) / (x - x);               // asin(|x|>1) is NaN
        }
        if (ix < 0x3fe00000) {                      // |x| < 0.5
            if (ix < 0x3e400000 && HUGE + x > 1.0) return x;            // |x| < 2**-27
            return x + x * asinR(x * x);
        }
        // 1 > |x| >= 0.5
        double w = 1.0 - Math.abs(x);
        double t = w * 0.5;
        double r = asinR(t);
        double s = StrictMath.sqrt(t);
        if (ix >= 0x3FEF3333) {                     // |x| > 0.975
            t = PIO2_HI - (2.0 * (s + s * r) - PIO2_LO);
        } else {
            w = __LO(s, 0);
            double c = (t - w * w) / (s + w);
            double p = 2.0 * s * r - (PIO2_LO - 2.0 * c);
            double q = pio4_hi - 2.0 * w;
            t = pio4_hi - (p - q);
        }
        return hx > 0 ? t : -t;
    }

    /** e_acos.c */
    static double acos(double x) {
        int hx = __HI(x);
        int ix = hx & 0x7fffffff;
        if (ix >= 0x3ff00000) {                     // |x| >= 1
            if (((ix - 0x3ff00000) | __LO(x)) == 0) return hx > 0 ? 0.0 : Math.PI + 2.0 * PIO2_LO;
            return (x - x) / (x - x);               // acos(|x|>1) is NaN
        }
        if (ix < 0x3fe00000) {                      // |x| < 0.5
            if (ix <= 0x3c600000) return PIO2_HI + PIO2_LO;             // |x| < 2**-57
            return PIO2_HI - (x - (PIO2_LO - x * asinR(x * x)));
        }
        if (hx < 0) {                               // x < -0.5
            double z = (1.0 + x) * 0.5;
            double s = StrictMath.sqrt(z);
            double w = asinR(z) * s - PIO2_LO;
            return Math.PI - 2.0 * (s + w);
        }
        double z = (1.0 - x) * 0.5;                 // x > 0.5
        double s = StrictMath.sqrt(z);
        double df = __LO(s, 0);
        double c = (z - df * df) / (s + df);
        double w = asinR(z) * s + c;
        return 2.0 * (df + w);
    }

    /** s_atan.c */
    static class Atan {
        private Atan() {
        }

        private static final double[] atanhi = {
            4.63647609000806093515e-01,             // atan(0.5)hi
            7.85398163397448278999e-01,             // atan(1.0)hi
            9.82793723247329054082e-01,             // atan(1.5)hi
            1.57079632679489655800e+00              // atan(inf)hi
        };
        private static final double[] atanlo = {
            2.26987774529616870924e-17, 3.06161699786838301793e-17,
            1.39033110312309984516e-17, 6.12323399573676603587e-17
        };
        private static final double
            aT0 =  3.33333333333329318027e-01, aT1 = -1.99999999998764832476e-01,
            aT2 =  1.42857142725034663711e-01, aT3 = -1.11111104054623557880e-01,
            aT4 =  9.09088713343650656196e-02, aT5 = -7.69187620504482999495e-02,
            aT6 =  6.66107313738753120669e-02, aT7 = -5.83357013379057348645e-02,
            aT8 =  4.97687799461593236017e-02, aT9 = -3.65315727442169155270e-02,
            aT10 = 1.62858201153657823623e-02;

        static double compute(double x) {
            int hx = __HI(x);
            int ix = hx & 0x7fffffff;
            int id;
            if (ix >= 0x44100000) {                 // if |x| >= 2^66
                if (ix > 0x7ff00000 || (ix == 0x7ff00000 && __LO(x) != 0)) return x + x;    // NaN
                return hx > 0 ? atanhi[3] + atanlo[3] : -atanhi[3] - atanlo[3];
            }
            if (ix < 0x3fdc0000) {                  // |x| < 0.4375
                if (ix < 0x3e200000 && HUGE + x > 1.0) return x;        // |x| < 2^-29
                id = -1;
            } else {
                x = Math.abs(x);
                if (ix < 0x3fe60000) {              // 7/16 <= |x| < 11/16
                    id = 0;
                    x = (2.0 * x - 1.0) / (2.0 + x);
                } else if (ix < 0x3ff30000) {       // 11/16 <= |x| < 19/16
                    id = 1;
                    x = (x - 1.0) / (x + 1.0);
                } else if (ix < 0x40038000) {       // |x| < 2.4375
                    id = 2;
                    x = (x - 1.5) / (1.0 + 1.5 * x);
                } else {                            // 2.4375 <= |x| < 2^66
                    id = 3;
                    x = -1.0 / x;
                }
            }
            // break the sum from i=0 to 10 of aT[i]z**(i+1) into odd and even poly
            double z = x * x;
            double w = z * z;
            double s1 = z * (aT0 + w * (aT2 + w * (aT4 + w * (aT6 + w * (aT8 + w * aT10)))));
            double s2 = w * (aT1 + w * (aT3 + w * (aT5 + w * (aT7 + w * aT9))));
            if (id < 0) return x - x * (s1 + s2);
            z = atanhi[id] - ((x * (s1 + s2) - atanlo[id]) - x);
            return hx < 0 ? -z : z;
        }
    }

    private static final double pi_o_4 = 7.8539816339744827900E-01, pi_o_2 = 1.5707963267948965580E+00, pi_lo = 1.2246467991473531772E-16;

    /** e_atan2.c */
    static double atan2(double y, double x) {
        if (Double.isNaN(x) || Double.isNaN(y)) return x + y;
        int hx = __HI(x), ix = hx & 0x7fffffff, lx = __LO(x);
        int hy = __HI(y), iy = hy & 0x7fffffff, ly = __LO(y);
        if (((hx - 0x3ff00000) | lx) == 0) return Atan.compute(y);      // x = 1.0
        int m = ((hy >> 31) & 1) | ((hx >> 30) & 2);                    // 2*sign(x)+sign(y)
        if ((iy | ly) == 0) {                       // when y = 0
            switch (m) {
                case 0:
                case 1:  return y;                  // atan(+-0,+anything) = +-0
                case 2:  return  Math.PI + TINY;         // atan(+0,-anything) = pi
                default: return -Math.PI - TINY;         // atan(-0,-anything) = -pi
            }
        }
        if ((ix | lx) == 0) return hy < 0 ? -pi_o_2 - TINY : pi_o_2 + TINY;     // when x = 0
        if (ix == 0x7ff00000) {                     // when x is INF
            if (iy == 0x7ff00000) {
                switch (m) {
                    case 0:  return  pi_o_4 + TINY;             // atan(+INF,+INF)
                    case 1:  return -pi_o_4 - TINY;             // atan(-INF,+INF)
                    case 2:  return  3.0 * pi_o_4 + TINY;       // atan(+INF,-INF)
                    default: return -3.0 * pi_o_4 - TINY;       // atan(-INF,-INF)
                }
            }
            switch (m) {
                case 0:  return  0.0;               // atan(+...,+INF)
                case 1:  return -0.0;               // atan(-...,+INF)
                case 2:  return  Math.PI + TINY;         // atan(+...,-INF)
                default: return -Math.PI - TINY;         // atan(-...,-INF)
            }
        }
        if (iy == 0x7ff00000) return hy < 0 ? -pi_o_2 - TINY : pi_o_2 + TINY;   // when y is INF
        // compute y/x
        double z;
        int k = (iy - ix) >> 20;
        if (k > 60) z = pi_o_2 + 0.5 * pi_lo;       // |y/x| > 2**60
        else if (hx < 0 && k < -60) z = 0.0;        // |y|/x < -2**60
        else z = Atan.compute(Math.abs(y / x));     // safe to do y/x
        switch (m) {
            case 0:  return z;                      // atan(+,+)
            case 1:  return -z;                     // atan(-,+)
            case 2:  return Math.PI - (z - pi_lo);       // atan(+,-)
            default: return (z - pi_lo) - Math.PI;       // atan(-,-)
        }
    }

    private static final double LN2_HI = 6.93147180369123816490e-01;
    private static final double LN2_LO = 1.90821492927058770002e-10;

    private static final double Lg1 = 6.666666666666735130e-01, Lg2 = 3.999999999940941908e-01,
        Lg3 = 2.857142874366239149e-01, Lg4 = 2.222219843214978396e-01,
        Lg5 = 1.818357216161805012e-01, Lg6 = 1.531383769920937332e-01,
        Lg7 = 1.479819860511658591e-01;

    /** e_log.c */
    static double log(double x) {
        double hfsq, R, dk;
        int hx = __HI(x), lx = __LO(x);
        int k = 0;
        if (hx < 0x00100000) {                      // x < 2**-1022
            if (((hx & 0x7fffffff) | lx) == 0) return -TWO54 / 0.0;     // log(+-0) = -inf
            if (hx < 0) return (x - x) / 0.0;       // log(-#) = NaN
            k -= 54;
            x *= TWO54;                             // subnormal number, scale up x
            hx = __HI(x);
        }
        if (hx >= 0x7ff00000) return x + x;
        k += (hx >> 20) - 1023;
        hx &= 0x000fffff;
        int i = (hx + 0x95f64) & 0x100000;
        x = __HI(x, hx | (i ^ 0x3ff00000));         // normalize x or x/2
        k += i >> 20;
        double f = x - 1.0;
        dk = (double) k;
        if ((0x000fffff & (2 + hx)) < 3) {          // |f| < 2**-20
            if (f == 0.0) return k == 0 ? 0.0 : dk * LN2_HI + dk * LN2_LO;
            R = f * f * (0.5 - 0.33333333333333333 * f);
            return k == 0 ? f - R : dk * LN2_HI - ((R - dk * LN2_LO) - f);
        }
        double s = f / (2.0 + f);
        double z = s * s;
        i = hx - 0x6147a;
        double w = z * z;
        int j = 0x6b851 - hx;
        double t1 = w * (Lg2 + w * (Lg4 + w * Lg6));
        double t2 = z * (Lg1 + w * (Lg3 + w * (Lg5 + w * Lg7)));
        i |= j;
        R = t2 + t1;
        if (i > 0) {
            hfsq = 0.5 * f * f;
            return k == 0 ? f - (hfsq - s * (hfsq + R))
                          : dk * LN2_HI - ((hfsq - (s * (hfsq + R) + dk * LN2_LO)) - f);
        }
        return k == 0 ? f - s * (f - R) : dk * LN2_HI - ((s * (f - R) - dk * LN2_LO) - f);
    }

    private static final double ivln10 = 4.34294481903251816668e-01, log10_2hi = 3.01029995663611771306e-01,
        log10_2lo = 3.69423907715893078616e-13;

    /** e_log10.c */
    static double log10(double x) {
        int hx = __HI(x), lx = __LO(x);
        int k = 0;
        if (hx < 0x00100000) {
            if (((hx & 0x7fffffff) | lx) == 0) return -TWO54 / 0.0;
            if (hx < 0) return (x - x) / 0.0;
            k -= 54;
            x *= TWO54;
            hx = __HI(x);
        }
        if (hx >= 0x7ff00000) return x + x;
        k += (hx >> 20) - 1023;
        int i = k >>> 31;
        hx = (hx & 0x000fffff) | ((0x3ff - i) << 20);
        double y = (double) (k + i);
        x = __HI(x, hx);
        double z = y * log10_2lo + ivln10 * log(x);
        return z + y * log10_2hi;
    }

    private static final double o_threshold = 7.09782712893383973096e+02, invln2 = 1.44269504088896338700e+00,
        Q1 = -3.33333333333331316428e-02, Q2 = 1.58730158725481460165e-03,
        Q3 = -7.93650757867487942473e-05, Q4 = 4.00821782732936239552e-06,
        Q5 = -2.01099218183624371326e-07;

    /** s_expm1.c */
    static double expm1(double x) {
        double y, c = 0, t;
        int k;
        int hx = __HI(x);
        boolean negative = hx < 0;
        hx &= 0x7fffffff;                           // high word of |x|
        // filter out huge and non-finite argument
        if (hx >= 0x4043687A) {                     // if |x| >= 56*ln2
            if (hx >= 0x40862E42) {                 // if |x| >= 709.78...
                if (hx >= 0x7ff00000) {
                    if (((hx & 0xfffff) | __LO(x)) != 0) return x + x;  // NaN
                    return negative ? -1.0 : x;     // exp(+-inf) = {inf,-1}
                }
                if (x > o_threshold) return HUGE * HUGE;                // overflow
            }
            if (negative) return TINY - 1.0;        // x < -56*ln2, return -1.0 with inexact
        }
        // argument reduction
        if (hx > 0x3fd62e42) {                      // if |x| > 0.5 ln2
            double hi, lo;
            if (hx < 0x3FF0A2B2) {                  // and |x| < 1.5 ln2
                if (!negative) {
                    hi = x - LN2_HI;
                    lo = LN2_LO;
                    k = 1;
                } else {
                    hi = x + LN2_HI;
                    lo = -LN2_LO;
                    k = -1;
                }
            } else {
                k = (int) (invln2 * x + (negative ? -0.5 : 0.5));
                t = k;
                hi = x - t * LN2_HI;                // t*ln2_hi is exact here
                lo = t * LN2_LO;
            }
            x = hi - lo;
            c = (hi - x) - lo;
        } else if (hx < 0x3c900000) {               // when |x| < 2**-54, return x
            t = HUGE + x;
            return x - (t - (HUGE + x));
        } else {
            k = 0;
        }
        // x is now in primary range
        double hfx = 0.5 * x;
        double hxs = x * hfx;
        double r1 = 1.0 + hxs * (Q1 + hxs * (Q2 + hxs * (Q3 + hxs * (Q4 + hxs * Q5))));
        t = 3.0 - r1 * hfx;
        double e = hxs * ((r1 - t) / (6.0 - x * t));
        if (k == 0) return x - (x * e - hxs);       // c is 0
        e = x * (e - c) - c;
        e -= hxs;
        if (k == -1) return 0.5 * (x - e) - 0.5;
        if (k == 1) return x < -0.25 ? -2.0 * (e - (x + 0.5)) : 1.0 + 2.0 * (x - e);
        if (k <= -2 || k > 56) {                    // suffice to return exp(x)-1
            y = 1.0 - (e - x);
            y = __HI(y, __HI(y) + (k << 20));       // add k to y's exponent
            return y - 1.0;
        }
        if (k < 20) {
            t = __HI(1.0, 0x3ff00000 - (0x200000 >> k));                // t = 1-2^-k
            y = t - (e - x);
        } else {
            t = __HI(1.0, (0x3ff - k) << 20);       // 2^-k
            y = x - (e + t);
            y += 1.0;
        }
        return __HI(y, __HI(y) + (k << 20));        // add k to y's exponent
    }

    private static final double Lp1 = 6.666666666666735130e-01, Lp2 = 3.999999999940941908e-01,
        Lp3 = 2.857142874366239149e-01, Lp4 = 2.222219843214978396e-01,
        Lp5 = 1.818357216161805012e-01, Lp6 = 1.531383769920937332e-01,
        Lp7 = 1.479819860511658591e-01;

    /** s_log1p.c */
    static double log1p(double x) {
        double f = 0, c = 0, u, R;
        int hu = 0;
        int hx = __HI(x);
        int ax = hx & 0x7fffffff;
        int k = 1;
        if (hx < 0x3FDA827A) {                      // x < 0.41422
            if (ax >= 0x3ff00000) {                 // x <= -1.0
                return x == -1.0 ? -TWO54 / 0.0 : (x - x) / (x - x);
            }
            if (ax < 0x3e200000) {                  // |x| < 2**-29
                if (TWO54 + x > 0.0 && ax < 0x3c900000) return x;       // |x| < 2**-54
                return x - x * x * 0.5;
            }
            if (hx > 0 || hx <= 0xbfd2bec3) {       // -0.2929 < x < 0.41422
                k = 0;
                f = x;
                hu = 1;
            }
        }
        if (hx >= 0x7ff00000) return x + x;
        if (k != 0) {
            if (hx < 0x43400000) {
                u = 1.0 + x;
                hu = __HI(u);
                k = (hu >> 20) - 1023;
                c = k > 0 ? 1.0 - (u - x) : x - (u - 1.0);              // correction term
                c /= u;
            } else {
                u = x;
                hu = __HI(u);
                k = (hu >> 20) - 1023;
                c = 0;
            }
            hu &= 0x000fffff;
            if (hu < 0x6a09e) {
                u = __HI(u, hu | 0x3ff00000);       // normalize u
            } else {
                k += 1;
                u = __HI(u, hu | 0x3fe00000);       // normalize u/2
                hu = (0x00100000 - hu) >> 2;
            }
            f = u - 1.0;
        }
        double hfsq = 0.5 * f * f;
        if (hu == 0) {                              // |f| < 2**-20
            if (f == 0.0) {
                if (k == 0) return 0.0;
                c += k * LN2_LO;
                return k * LN2_HI + c;
            }
            R = hfsq * (1.0 - 0.66666666666666666 * f);
            return k == 0 ? f - R : k * LN2_HI - ((R - (k * LN2_LO + c)) - f);
        }
        double s = f / (2.0 + f);
        double z = s * s;
        R = z * (Lp1 + z * (Lp2 + z * (Lp3 + z * (Lp4 + z * (Lp5 + z * (Lp6 + z * Lp7))))));
        return k == 0 ? f - (hfsq - s * (hfsq + R))
                      : k * LN2_HI - ((hfsq - (s * (hfsq + R) + (k * LN2_LO + c))) - f);
    }

    /** |x| up to log(2*max): the end of e_sinh.c and e_cosh.c; infinite above. */
    private static double halfExp(double h, double x, int ix) {
        x = Math.abs(x);
        if (ix < 0x40862E42) return h * StrictMath.exp(x);              // up to log(maxdouble)
        if (ix < 0x408633CE || (ix == 0x408633ce && (__LO(x) & 0xffffffffL) <= 0x8fb9f87dL)) {
            double w = StrictMath.exp(0.5 * x);
            return (h * w) * w;
        }
        return h * Double.POSITIVE_INFINITY;
    }

    /** e_sinh.c */
    static double sinh(double x) {
        int jx = __HI(x);
        int ix = jx & 0x7fffffff;
        if (ix >= 0x7ff00000) return x + x;         // x is INF or NaN
        double h = jx < 0 ? -0.5 : 0.5;
        if (ix < 0x40360000) {                      // |x| < 22
            if (ix < 0x3e300000 && 1.0e307 + x > 1.0) return x;         // |x| < 2**-28
            double t = expm1(Math.abs(x));
            if (ix < 0x3ff00000) return h * (2.0 * t - t * t / (t + 1.0));
            return h * (t + t / (t + 1.0));
        }
        return halfExp(h, x, ix);
    }

    /** e_cosh.c */
    static double cosh(double x) {
        int ix = __HI(x) & 0x7fffffff;
        if (ix >= 0x7ff00000) return x * x;         // x is INF or NaN
        if (ix < 0x3fd62e43) {                      // |x| in [0,0.5*ln2]
            double t = expm1(Math.abs(x));
            double w = 1.0 + t;
            if (ix < 0x3c800000) return w;          // cosh(tiny) = 1
            return 1.0 + (t * t) / (w + w);
        }
        if (ix < 0x40360000) {                      // |x| in [0.5*ln2,22]
            double t = StrictMath.exp(Math.abs(x));
            return 0.5 * t + 0.5 / t;
        }
        return halfExp(0.5, x, ix);
    }

    /** s_tanh.c */
    static double tanh(double x) {
        double t, z;
        int jx = __HI(x);
        int ix = jx & 0x7fffffff;
        if (ix >= 0x7ff00000) return jx >= 0 ? 1.0 / x + 1.0 : 1.0 / x - 1.0;
        if (ix < 0x40360000) {                      // |x| < 22
            if (ix < 0x3c800000) return x * (1.0 + x);                  // |x| < 2**-55
            if (ix >= 0x3ff00000) {                 // |x| >= 1
                t = expm1(2.0 * Math.abs(x));
                z = 1.0 - 2.0 / (t + 2.0);
            } else {
                t = expm1(-2.0 * Math.abs(x));
                z = -t / (t + 2.0);
            }
        } else {
            z = 1.0 - TINY;                         // |x| > 22, return +-1
        }
        return jx >= 0 ? z : -z;
    }

    /** e_remainder.c: x - n*p, exactly, n the even one of two nearest. */
    static double remainder(double x, double p) {
        if (p == 0.0 || Double.isNaN(p) || !Double.isFinite(x)) return (x * p) / (x * p);
        double a = Math.abs(x);
        p = Math.abs(p);
        if (p <= Double.MAX_VALUE / 2) a = a % (p + p);                 // now a < 2p
        if (a == p) return 0.0 * x;
        if (p < 0x1.0p-1021) {
            if (a + a > p) {
                a -= p;
                if (a + a >= p) a -= p;
            }
        } else {
            double half = 0.5 * p;
            if (a > half) {
                a -= p;
                if (a >= half) a -= p;
            }
        }
        return __HI(x) < 0 ? -a : a;
    }
}
