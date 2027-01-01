/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.codec.Mp3Tables;
import java.util.Arrays;

public final class Mp3Decoder
implements AudioDecoder {
    private static final int MAX_BITRESERVOIR_BYTES = 511;
    private static final int MAX_L3_FRAME_PAYLOAD_BYTES = 2304;
    private static final int SHORT_BLOCK_TYPE = 2;
    private static final int STOP_BLOCK_TYPE = 3;
    private static final int MODE_MONO = 3;
    private static final int MODE_JOINT_STEREO = 1;
    private static final int HDR_SIZE = 4;
    private static final int BITS_DEQUANTIZER_OUT = -1;
    private static final int MAX_SCF = 41;
    private static final int MAX_SCFI = 44;
    private final int sampleRate;
    private final int channels;
    private final float[][] mdctOverlap = new float[2][288];
    private final float[] qmfState = new float[960];
    private int reserv;
    private final byte[] reservBuf = new byte[511];
    private final int[] header = new int[4];
    private boolean haveHeader;
    private final Bits frameBits = new Bits();
    private final Bits mainBits = new Bits();
    private final byte[] maindata = new byte[2831];
    private final GrInfo[] grInfo = new GrInfo[]{new GrInfo(), new GrInfo(), new GrInfo(), new GrInfo()};
    private final float[] grbuf = new float[1152];
    private final float[] scf = new float[40];
    private final float[] syn = new float[2112];
    private final int[][] istPos = new int[2][39];
    private final float[] pcm = new float[2304];
    private final ScaleInfo scaleInfo = new ScaleInfo();
    private static final int[][][] HALFRATE = new int[][][]{new int[][]{{0, 4, 8, 12, 16, 20, 24, 28, 32, 40, 48, 56, 64, 72, 80}, {0, 4, 8, 12, 16, 20, 24, 28, 32, 40, 48, 56, 64, 72, 80}, {0, 16, 24, 28, 32, 40, 48, 56, 64, 72, 80, 88, 96, 112, 128}}, new int[][]{{0, 16, 20, 24, 28, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160}, {0, 16, 24, 28, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192}, {0, 16, 32, 48, 64, 80, 96, 112, 128, 144, 160, 176, 192, 208, 224}}};
    private static final int[][] ALLOC_L1 = new int[][]{{76, 4, 32}};
    private static final int[][] ALLOC_L2M2 = new int[][]{{60, 4, 4}, {44, 3, 7}, {44, 2, 19}};
    private static final int[][] ALLOC_L2M1 = new int[][]{{0, 4, 3}, {16, 4, 8}, {32, 3, 12}, {40, 2, 7}};
    private static final int[][] ALLOC_L2M1_LOWRATE = new int[][]{{44, 4, 2}, {44, 3, 10}};
    private static final float[] DEQ_L12 = Mp3Decoder.deqL12();
    private static final int[] BITALLOC_CODE_TAB = new int[]{0, 17, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 0, 17, 18, 3, 19, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 16, 0, 17, 18, 3, 19, 4, 5, 16, 0, 17, 18, 16, 0, 17, 18, 19, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 0, 17, 18, 3, 19, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 0, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    private static final int[][] SCF_LONG = new int[][]{{6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54, 0}, {12, 12, 12, 12, 12, 12, 16, 20, 24, 28, 32, 40, 48, 56, 64, 76, 90, 2, 2, 2, 2, 2, 0}, {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54, 0}, {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 18, 22, 26, 32, 38, 46, 54, 62, 70, 76, 36, 0}, {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54, 0}, {4, 4, 4, 4, 4, 4, 6, 6, 8, 8, 10, 12, 16, 20, 24, 28, 34, 42, 50, 54, 76, 158, 0}, {4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 10, 12, 16, 18, 22, 28, 34, 40, 46, 54, 54, 192, 0}, {4, 4, 4, 4, 4, 4, 6, 6, 8, 10, 12, 16, 20, 24, 30, 38, 46, 56, 68, 84, 102, 26, 0}};
    private static final int[][] SCF_SHORT = new int[][]{{4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0}, {8, 8, 8, 8, 8, 8, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 24, 24, 24, 28, 28, 28, 36, 36, 36, 2, 2, 2, 2, 2, 2, 2, 2, 2, 26, 26, 26, 0}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 14, 14, 14, 18, 18, 18, 26, 26, 26, 32, 32, 32, 42, 42, 42, 18, 18, 18, 0}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 32, 32, 32, 44, 44, 44, 12, 12, 12, 0}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 22, 22, 22, 30, 30, 30, 56, 56, 56, 0}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6, 10, 10, 10, 12, 12, 12, 14, 14, 14, 16, 16, 16, 20, 20, 20, 26, 26, 26, 66, 66, 66, 0}, {4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 26, 26, 26, 34, 34, 34, 42, 42, 42, 12, 12, 12, 0}};
    private static final int[][] SCF_MIXED = new int[][]{{6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0}, {12, 12, 12, 4, 4, 4, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 24, 24, 24, 28, 28, 28, 36, 36, 36, 2, 2, 2, 2, 2, 2, 2, 2, 2, 26, 26, 26, 0}, {6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 14, 14, 14, 18, 18, 18, 26, 26, 26, 32, 32, 32, 42, 42, 42, 18, 18, 18, 0}, {6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 32, 32, 32, 44, 44, 44, 12, 12, 12, 0}, {6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0}, {4, 4, 4, 4, 4, 4, 6, 6, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 22, 22, 22, 30, 30, 30, 56, 56, 56, 0}, {4, 4, 4, 4, 4, 4, 6, 6, 4, 4, 4, 6, 6, 6, 6, 6, 6, 10, 10, 10, 12, 12, 12, 14, 14, 14, 16, 16, 16, 20, 20, 20, 26, 26, 26, 66, 66, 66, 0}, {4, 4, 4, 4, 4, 4, 6, 6, 4, 4, 4, 6, 6, 6, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 26, 26, 26, 34, 34, 34, 42, 42, 42, 12, 12, 12, 0}};
    private static final float[] EXPFRAC = new float[]{9.313226E-10f, 7.831458E-10f, 6.585445E-10f, 5.537677E-10f};
    private static final int[][] SCF_PARTITIONS = new int[][]{{6, 5, 5, 5, 6, 5, 5, 5, 6, 5, 7, 3, 11, 10, 0, 0, 7, 7, 7, 0, 6, 6, 6, 3, 8, 8, 5, 0}, {8, 9, 6, 12, 6, 9, 9, 9, 6, 9, 12, 6, 15, 18, 0, 0, 6, 15, 12, 0, 6, 12, 9, 6, 6, 18, 9, 0}, {9, 9, 6, 12, 9, 9, 9, 9, 9, 9, 12, 6, 18, 18, 0, 0, 12, 12, 12, 0, 12, 9, 9, 6, 15, 12, 9, 0}};
    private static final int[] SCFC_DECODE = new int[]{0, 1, 2, 3, 12, 5, 6, 7, 9, 10, 11, 13, 14, 15, 18, 19};
    private static final int[] MOD = new int[]{5, 5, 4, 4, 5, 5, 4, 1, 4, 3, 1, 1, 5, 6, 6, 1, 4, 4, 4, 1, 4, 3, 1, 1};
    private static final int[] PREAMP = new int[]{1, 1, 1, 1, 2, 2, 3, 3, 3, 2};
    private final int[] iscf = new int[40];
    private final int[] scfSize = new int[4];
    private static final float[] POW43 = new float[]{0.0f, -1.0f, -2.519842f, -4.326749f, -6.349604f, -8.54988f, -10.902724f, -13.390518f, -16.0f, -18.720755f, -21.544348f, -24.463781f, -27.473143f, -30.56735f, -33.741993f, -36.99318f, 0.0f, 1.0f, 2.519842f, 4.326749f, 6.349604f, 8.54988f, 10.902724f, 13.390518f, 16.0f, 18.720755f, 21.544348f, 24.463781f, 27.473143f, 30.56735f, 33.741993f, 36.99318f, 40.317474f, 43.71179f, 47.173344f, 50.69963f, 54.288353f, 57.93741f, 61.644863f, 65.40894f, 69.22798f, 73.10044f, 77.024895f, 81.0f, 85.02449f, 89.09719f, 93.21697f, 97.3828f, 101.593666f, 105.84863f, 110.146805f, 114.48732f, 118.869385f, 123.292206f, 127.755066f, 132.25725f, 136.79808f, 141.3769f, 145.99312f, 150.64612f, 155.33533f, 160.0602f, 164.8202f, 169.61482f, 174.44357f, 179.30598f, 184.20157f, 189.12991f, 194.09058f, 199.08315f, 204.10721f, 209.16238f, 214.24829f, 219.36456f, 224.51085f, 229.68678f, 234.89206f, 240.12633f, 245.38928f, 250.6806f, 256.0f, 261.34717f, 266.72183f, 272.12372f, 277.55255f, 283.00806f, 288.48996f, 293.99805f, 299.53207f, 305.09177f, 310.6769f, 316.28726f, 321.92258f, 327.5827f, 333.26736f, 338.97638f, 344.70956f, 350.46664f, 356.24747f, 362.05188f, 367.8796f, 373.73053f, 379.60443f, 385.50113f, 391.4205f, 397.3623f, 403.32642f, 409.31268f, 415.3209f, 421.3509f, 427.4026f, 433.47574f, 439.57028f, 445.68597f, 451.82275f, 457.98044f, 464.15887f, 470.35797f, 476.57755f, 482.81744f, 489.0776f, 495.35788f, 501.65808f, 507.97815f, 514.31793f, 520.6773f, 527.0562f, 533.4544f, 539.8719f, 546.3085f, 552.76404f, 559.2386f, 565.7319f, 572.2439f, 578.7744f, 585.3235f, 591.89087f, 598.47656f, 605.08044f, 611.70233f, 618.3422f, 625.0f, 631.67554f, 638.3688f, 645.0796f};
    private static final short[] TABS = Mp3Tables.TABS;
    private static final int[] TAB32 = new int[]{130, 162, 193, 209, 44, 28, 76, 140, 9, 9, 9, 9, 9, 9, 9, 9, 190, 254, 222, 238, 126, 94, 157, 157, 109, 61, 173, 205};
    private static final int[] TAB33 = new int[]{252, 236, 220, 204, 188, 172, 156, 140, 124, 108, 92, 76, 60, 44, 28, 12};
    private static final int[] TABINDEX = new int[]{0, 32, 64, 98, 0, 132, 180, 218, 292, 364, 426, 538, 648, 746, 0, 1126, 1460, 1460, 1460, 1460, 1460, 1460, 1460, 1460, 1842, 1842, 1842, 1842, 1842, 1842, 1842, 1842};
    private static final int[] LINBITS = new int[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 6, 8, 10, 13, 4, 5, 6, 7, 8, 9, 11, 13};
    private int cache;
    private int sh;
    private int nextPtr;
    private Bits hbs;
    private static final float[] PAN = new float[]{0.0f, 1.0f, 0.21132487f, 0.7886751f, 0.3660254f, 0.6339746f, 0.5f, 0.5f, 0.6339746f, 0.3660254f, 0.7886751f, 0.21132487f, 1.0f, 0.0f};
    private final int[] maxBand = new int[3];
    private static final float[][] AA = new float[][]{{0.8574929f, 0.881742f, 0.94962865f, 0.9833146f, 0.9955178f, 0.9991606f, 0.9998992f, 0.99999315f}, {0.51449573f, 0.47173196f, 0.31337744f, 0.1819132f, 0.09457419f, 0.04096558f, 0.01419856f, 0.00369997f}};
    private static final float[] TWID9 = new float[]{0.7372773f, 0.7933533f, 0.8433915f, 0.8870108f, 0.9238795f, 0.95371693f, 0.976296f, 0.9914449f, 0.99904823f, 0.6755902f, 0.6087614f, 0.53729963f, 0.4617486f, 0.38268343f, 0.3007058f, 0.2164396f, 0.13052619f, 0.04361938f};
    private final float[] co = new float[9];
    private final float[] si = new float[9];
    private static final float[] TWID3 = new float[]{0.7933533f, 0.9238795f, 0.9914449f, 0.6087614f, 0.38268343f, 0.13052619f};
    private final float[] co3 = new float[3];
    private final float[] si3 = new float[3];
    private final float[] tmp18 = new float[18];
    private static final float[][] MDCT_WINDOW = new float[][]{{0.99904823f, 0.9914449f, 0.976296f, 0.95371693f, 0.9238795f, 0.8870108f, 0.8433915f, 0.7933533f, 0.7372773f, 0.04361938f, 0.13052619f, 0.2164396f, 0.3007058f, 0.38268343f, 0.4617486f, 0.53729963f, 0.6087614f, 0.6755902f}, {1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.9914449f, 0.9238795f, 0.7933533f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.13052619f, 0.38268343f, 0.6087614f}};
    private static final float[] SEC = new float[]{10.190008f, 0.500603f, 0.5024193f, 3.4076085f, 0.50547093f, 0.5224986f, 2.057781f, 0.5154473f, 0.56694406f, 1.4841646f, 0.5310426f, 0.6468218f, 1.1694399f, 0.5531039f, 0.7881546f, 0.9725682f, 0.582935f, 1.0606776f, 0.8393496f, 0.6225041f, 1.7224472f, 0.7445363f, 0.6748083f, 5.1011486f};
    private final float[][] t = new float[4][8];
    private static final float SCALE = 3.0517578E-5f;
    private static final float[] WIN = new float[]{-1.0f, 26.0f, -31.0f, 208.0f, 218.0f, 401.0f, -519.0f, 2063.0f, 2000.0f, 4788.0f, -5517.0f, 7134.0f, 5959.0f, 35640.0f, -39336.0f, 74992.0f, -1.0f, 24.0f, -35.0f, 202.0f, 222.0f, 347.0f, -581.0f, 2080.0f, 1952.0f, 4425.0f, -5879.0f, 7640.0f, 5288.0f, 33791.0f, -41176.0f, 74856.0f, -1.0f, 21.0f, -38.0f, 196.0f, 225.0f, 294.0f, -645.0f, 2087.0f, 1893.0f, 4063.0f, -6237.0f, 8092.0f, 4561.0f, 31947.0f, -43006.0f, 74630.0f, -1.0f, 19.0f, -41.0f, 190.0f, 227.0f, 244.0f, -711.0f, 2085.0f, 1822.0f, 3705.0f, -6589.0f, 8492.0f, 3776.0f, 30112.0f, -44821.0f, 74313.0f, -1.0f, 17.0f, -45.0f, 183.0f, 228.0f, 197.0f, -779.0f, 2075.0f, 1739.0f, 3351.0f, -6935.0f, 8840.0f, 2935.0f, 28289.0f, -46617.0f, 73908.0f, -1.0f, 16.0f, -49.0f, 176.0f, 228.0f, 153.0f, -848.0f, 2057.0f, 1644.0f, 3004.0f, -7271.0f, 9139.0f, 2037.0f, 26482.0f, -48390.0f, 73415.0f, -2.0f, 14.0f, -53.0f, 169.0f, 227.0f, 111.0f, -919.0f, 2032.0f, 1535.0f, 2663.0f, -7597.0f, 9389.0f, 1082.0f, 24694.0f, -50137.0f, 72835.0f, -2.0f, 13.0f, -58.0f, 161.0f, 224.0f, 72.0f, -991.0f, 2001.0f, 1414.0f, 2330.0f, -7910.0f, 9592.0f, 70.0f, 22929.0f, -51853.0f, 72169.0f, -2.0f, 11.0f, -63.0f, 154.0f, 221.0f, 36.0f, -1064.0f, 1962.0f, 1280.0f, 2006.0f, -8209.0f, 9750.0f, -998.0f, 21189.0f, -53534.0f, 71420.0f, -2.0f, 10.0f, -68.0f, 147.0f, 215.0f, 2.0f, -1137.0f, 1919.0f, 1131.0f, 1692.0f, -8491.0f, 9863.0f, -2122.0f, 19478.0f, -55178.0f, 70590.0f, -3.0f, 9.0f, -73.0f, 139.0f, 208.0f, -29.0f, -1210.0f, 1870.0f, 970.0f, 1388.0f, -8755.0f, 9935.0f, -3300.0f, 17799.0f, -56778.0f, 69679.0f, -3.0f, 8.0f, -79.0f, 132.0f, 200.0f, -57.0f, -1283.0f, 1817.0f, 794.0f, 1095.0f, -8998.0f, 9966.0f, -4533.0f, 16155.0f, -58333.0f, 68692.0f, -4.0f, 7.0f, -85.0f, 125.0f, 189.0f, -83.0f, -1356.0f, 1759.0f, 605.0f, 814.0f, -9219.0f, 9959.0f, -5818.0f, 14548.0f, -59838.0f, 67629.0f, -4.0f, 7.0f, -91.0f, 117.0f, 177.0f, -106.0f, -1428.0f, 1698.0f, 402.0f, 545.0f, -9416.0f, 9916.0f, -7154.0f, 12980.0f, -61289.0f, 66494.0f, -5.0f, 6.0f, -97.0f, 111.0f, 163.0f, -127.0f, -1498.0f, 1634.0f, 185.0f, 288.0f, -9585.0f, 9838.0f, -8540.0f, 11455.0f, -62684.0f, 65290.0f};
    private final float[] a4 = new float[4];
    private final float[] b4 = new float[4];

    public Mp3Decoder(int sampleRate, int channels) {
        this.sampleRate = sampleRate;
        this.channels = channels;
    }

    @Override
    public int sampleRate() {
        return this.sampleRate;
    }

    @Override
    public int channels() {
        return this.channels;
    }

    @Override
    public int maxSamples() {
        return 1152;
    }

    @Override
    public void reset() {
        for (float[] overlap : this.mdctOverlap) {
            Arrays.fill(overlap, 0.0f);
        }
        Arrays.fill(this.qmfState, 0.0f);
        this.reserv = 0;
        this.haveHeader = false;
    }

    @Override
    public int decode(Packet packet, float[][] out) {
        byte[] data = packet.data();
        int at = packet.offset();
        int length = packet.length();
        if (length < 4) {
            return 0;
        }
        int[] h = new int[]{data[at] & 0xFF, data[at + 1] & 0xFF, data[at + 2] & 0xFF, data[at + 3] & 0xFF};
        if (!Mp3Decoder.hdrValid(h)) {
            return 0;
        }
        if (this.haveHeader && !Mp3Decoder.hdrCompare(this.header, h)) {
            this.reset();
        }
        System.arraycopy(h, 0, this.header, 0, 4);
        this.haveHeader = true;
        int nch = Mp3Decoder.isMono(h) ? 1 : 2;
        int samples = this.decodeFrame(data, at, length, h, nch);
        int written = Math.min(samples, out[0].length);
        for (int i = 0; i < written; ++i) {
            float left = this.pcm[i * nch];
            float right = nch == 2 ? this.pcm[i * nch + 1] : left;
            out[0][i] = left;
            if (out.length <= 1) continue;
            out[1][i] = this.channels == 1 ? left : right;
        }
        return written;
    }

    private int decodeFrame(byte[] data, int at, int length, int[] h, int nch) {
        this.frameBits.init(data, at + 4, length - 4);
        if (Mp3Decoder.isCrc(h)) {
            this.frameBits.get(16);
        }
        int layer = 4 - Mp3Decoder.getLayer(h);
        int out = 0;
        if (layer == 3) {
            int mainDataBegin = this.readSideInfo(this.frameBits, h);
            if (mainDataBegin < 0 || this.frameBits.pos > this.frameBits.limit) {
                this.reset();
                return 0;
            }
            boolean success = this.restoreReservoir(mainDataBegin);
            if (success) {
                int granules = Mp3Decoder.testMpeg1(h) ? 2 : 1;
                for (int igr = 0; igr < granules; ++igr) {
                    Arrays.fill(this.grbuf, 0.0f);
                    this.l3Decode(h, igr * nch, nch);
                    this.synthGranule(this.grbuf, 18, nch, this.pcm, out * nch);
                    out += 576;
                }
            }
            this.saveReservoir();
            return success ? Mp3Decoder.frameSamples(h) : 0;
        }
        Mp3Decoder.readScaleInfo(h, this.frameBits, this.scaleInfo);
        Arrays.fill(this.grbuf, 0.0f);
        int i = 0;
        for (int igr = 0; igr < 3; ++igr) {
            if ((i += Mp3Decoder.dequantizeGranule(this.grbuf, i, this.frameBits, this.scaleInfo, layer | 1)) == 12) {
                i = 0;
                Mp3Decoder.applyScf384(this.scaleInfo, igr, this.grbuf);
                this.synthGranule(this.grbuf, 12, nch, this.pcm, out * nch);
                Arrays.fill(this.grbuf, 0.0f);
                out += 384;
            }
            if (this.frameBits.pos <= this.frameBits.limit) continue;
            this.reset();
            return 0;
        }
        return Mp3Decoder.frameSamples(h);
    }

    private static boolean isMono(int[] h) {
        return (h[3] & 0xC0) == 192;
    }

    private static boolean isMsStereo(int[] h) {
        return (h[3] & 0xE0) == 96;
    }

    private static boolean isFreeFormat(int[] h) {
        return (h[2] & 0xF0) == 0;
    }

    private static boolean isCrc(int[] h) {
        return (h[1] & 1) == 0;
    }

    private static boolean testPadding(int[] h) {
        return (h[2] & 2) != 0;
    }

    private static boolean testMpeg1(int[] h) {
        return (h[1] & 8) != 0;
    }

    private static boolean testNotMpeg25(int[] h) {
        return (h[1] & 0x10) != 0;
    }

    private static boolean testIStereo(int[] h) {
        return (h[3] & 0x10) != 0;
    }

    private static boolean testMsStereo(int[] h) {
        return (h[3] & 0x20) != 0;
    }

    private static int getStereoMode(int[] h) {
        return h[3] >> 6 & 3;
    }

    private static int getStereoModeExt(int[] h) {
        return h[3] >> 4 & 3;
    }

    private static int getLayer(int[] h) {
        return h[1] >> 1 & 3;
    }

    private static int getBitrate(int[] h) {
        return h[2] >> 4;
    }

    private static int getSampleRate(int[] h) {
        return h[2] >> 2 & 3;
    }

    private static int getMySampleRate(int[] h) {
        return Mp3Decoder.getSampleRate(h) + ((h[1] >> 3 & 1) + (h[1] >> 4 & 1)) * 3;
    }

    private static boolean isFrame576(int[] h) {
        return (h[1] & 0xE) == 2;
    }

    private static boolean isLayer1(int[] h) {
        return (h[1] & 6) == 6;
    }

    public static boolean hdrValid(int[] h) {
        return h[0] == 255 && ((h[1] & 0xF0) == 240 || (h[1] & 0xFE) == 226) && Mp3Decoder.getLayer(h) != 0 && Mp3Decoder.getBitrate(h) != 15 && Mp3Decoder.getSampleRate(h) != 3;
    }

    public static boolean hdrCompare(int[] h1, int[] h2) {
        return Mp3Decoder.hdrValid(h2) && ((h1[1] ^ h2[1]) & 0xFE) == 0 && ((h1[2] ^ h2[2]) & 0xC) == 0 && !(Mp3Decoder.isFreeFormat(h1) ^ Mp3Decoder.isFreeFormat(h2));
    }

    public static int bitrateKbps(int[] h) {
        return 2 * HALFRATE[Mp3Decoder.testMpeg1(h) ? 1 : 0][Mp3Decoder.getLayer(h) - 1][Mp3Decoder.getBitrate(h)];
    }

    public static int sampleRateHz(int[] h) {
        int[] hz = new int[]{44100, 48000, 32000};
        return hz[Mp3Decoder.getSampleRate(h)] >> (Mp3Decoder.testMpeg1(h) ? 0 : 1) >> (Mp3Decoder.testNotMpeg25(h) ? 0 : 1);
    }

    public static int frameSamples(int[] h) {
        return Mp3Decoder.isLayer1(h) ? 384 : 1152 >> (Mp3Decoder.isFrame576(h) ? 1 : 0);
    }

    public static int frameBytes(int[] h, int freeFormatSize) {
        int bytes = Mp3Decoder.frameSamples(h) * Mp3Decoder.bitrateKbps(h) * 125 / Mp3Decoder.sampleRateHz(h);
        if (Mp3Decoder.isLayer1(h)) {
            bytes &= 0xFFFFFFFC;
        }
        return bytes != 0 ? bytes : freeFormatSize;
    }

    public static int padding(int[] h) {
        return Mp3Decoder.testPadding(h) ? (Mp3Decoder.isLayer1(h) ? 4 : 1) : 0;
    }

    public static int channelsOf(int[] h) {
        return Mp3Decoder.isMono(h) ? 1 : 2;
    }

    private static int[][] subbandAllocTable(int[] h, ScaleInfo sci) {
        int nbands;
        int[][] alloc;
        int stereoBands;
        int mode = Mp3Decoder.getStereoMode(h);
        int n = mode == 3 ? 0 : (stereoBands = mode == 1 ? (Mp3Decoder.getStereoModeExt(h) << 2) + 4 : 32);
        if (Mp3Decoder.isLayer1(h)) {
            alloc = ALLOC_L1;
            nbands = 32;
        } else if (!Mp3Decoder.testMpeg1(h)) {
            alloc = ALLOC_L2M2;
            nbands = 30;
        } else {
            int sampleRateIdx = Mp3Decoder.getSampleRate(h);
            int kbps = Mp3Decoder.bitrateKbps(h) >> (mode != 3 ? 1 : 0);
            if (kbps == 0) {
                kbps = 192;
            }
            alloc = ALLOC_L2M1;
            nbands = 27;
            if (kbps < 56) {
                alloc = ALLOC_L2M1_LOWRATE;
                nbands = sampleRateIdx == 2 ? 12 : 8;
            } else if (kbps >= 96 && sampleRateIdx != 1) {
                nbands = 30;
            }
        }
        sci.totalBands = nbands;
        sci.stereoBands = Math.min(stereoBands, nbands);
        return alloc;
    }

    private static float[] deqL12() {
        int[] divisors = new int[]{3, 7, 15, 31, 63, 127, 255, 511, 1023, 2047, 4095, 8191, 16383, Short.MAX_VALUE, 65535, 3, 5, 9};
        float[] table = new float[54];
        for (int i = 0; i < 18; ++i) {
            table[i * 3] = 9.536743E-7f / (float)divisors[i];
            table[i * 3 + 1] = 7.569318E-7f / (float)divisors[i];
            table[i * 3 + 2] = 6.007772E-7f / (float)divisors[i];
        }
        return table;
    }

    private static void readScalefactors(Bits bs, int[] pba, int[] scfcod, int bands, float[] scf) {
        int s = 0;
        for (int i = 0; i < bands; ++i) {
            float value = 0.0f;
            int ba = pba[i];
            int mask = ba != 0 ? 4 + (19 >> scfcod[i] & 3) : 0;
            for (int m = 4; m != 0; m >>= 1) {
                if ((mask & m) != 0) {
                    int b = bs.get(6);
                    value = DEQ_L12[ba * 3 - 6 + b % 3] * (float)(0x200000 >> b / 3);
                }
                scf[s++] = value;
            }
        }
    }

    private static void readScaleInfo(int[] h, Bits bs, ScaleInfo sci) {
        int i;
        int[][] subbandAlloc = Mp3Decoder.subbandAllocTable(h, sci);
        int alloc = 0;
        int k = 0;
        int baBits = 0;
        int baCodeTab = 0;
        for (i = 0; i < sci.totalBands; ++i) {
            int ba;
            if (i == k) {
                k += subbandAlloc[alloc][2];
                baBits = subbandAlloc[alloc][1];
                baCodeTab = subbandAlloc[alloc][0];
                ++alloc;
            }
            sci.bitalloc[2 * i] = ba = BITALLOC_CODE_TAB[baCodeTab + bs.get(baBits)];
            if (i < sci.stereoBands) {
                ba = BITALLOC_CODE_TAB[baCodeTab + bs.get(baBits)];
            }
            sci.bitalloc[2 * i + 1] = sci.stereoBands != 0 ? ba : 0;
        }
        for (i = 0; i < 2 * sci.totalBands; ++i) {
            sci.scfcod[i] = sci.bitalloc[i] != 0 ? (Mp3Decoder.isLayer1(h) ? 2 : bs.get(2)) : 6;
        }
        Mp3Decoder.readScalefactors(bs, sci.bitalloc, sci.scfcod, sci.totalBands * 2, sci.scf);
        for (i = sci.stereoBands; i < sci.totalBands; ++i) {
            sci.bitalloc[2 * i + 1] = 0;
        }
    }

    private static int dequantizeGranule(float[] grbuf, int base, Bits bs, ScaleInfo sci, int groupSize) {
        int choff = 576;
        for (int j = 0; j < 4; ++j) {
            int dst = base + groupSize * j;
            for (int i = 0; i < 2 * sci.totalBands; ++i) {
                int ba = sci.bitalloc[i];
                if (ba != 0) {
                    if (ba < 17) {
                        int half = (1 << ba - 1) - 1;
                        for (int k = 0; k < groupSize; ++k) {
                            grbuf[dst + k] = bs.get(ba) - half;
                        }
                    } else {
                        int mod = (2 << ba - 17) + 1;
                        int code = bs.get(mod + 2 - (mod >> 3));
                        int k = 0;
                        while (k < groupSize) {
                            grbuf[dst + k] = code % mod - mod / 2;
                            ++k;
                            code /= mod;
                        }
                    }
                }
                dst += choff;
                choff = 18 - choff;
            }
        }
        return groupSize * 4;
    }

    private static void applyScf384(ScaleInfo sci, int scfOffset, float[] dst) {
        System.arraycopy(dst, sci.stereoBands * 18, dst, 576 + sci.stereoBands * 18, (sci.totalBands - sci.stereoBands) * 18);
        int d = 0;
        int s = scfOffset;
        int i = 0;
        while (i < sci.totalBands) {
            for (int k = 0; k < 12; ++k) {
                int n = d + k;
                dst[n] = dst[n] * sci.scf[s];
                int n2 = d + k + 576;
                dst[n2] = dst[n2] * sci.scf[s + 3];
            }
            ++i;
            d += 18;
            s += 6;
        }
    }

    private int readSideInfo(Bits bs, int[] h) {
        int mainDataBegin;
        int grCount;
        int srIdx;
        int scfsi = 0;
        int partSum = 0;
        srIdx -= (srIdx = Mp3Decoder.getMySampleRate(h)) != 0 ? 1 : 0;
        int n = grCount = Mp3Decoder.isMono(h) ? 1 : 2;
        if (Mp3Decoder.testMpeg1(h)) {
            mainDataBegin = bs.get(9);
            scfsi = bs.get(7 + (grCount *= 2));
        } else {
            mainDataBegin = bs.get(8 + grCount) >> grCount;
        }
        int g = 0;
        do {
            int tables;
            GrInfo gr = this.grInfo[g];
            if (Mp3Decoder.isMono(h)) {
                scfsi <<= 4;
            }
            gr.partLength = bs.get(12);
            partSum += gr.partLength;
            gr.bigValues = bs.get(9);
            if (gr.bigValues > 288) {
                return -1;
            }
            gr.globalGain = bs.get(8);
            gr.scalefacCompress = bs.get(Mp3Decoder.testMpeg1(h) ? 4 : 9);
            gr.sfbtab = SCF_LONG[srIdx];
            gr.nLongSfb = 22;
            gr.nShortSfb = 0;
            if (bs.get(1) != 0) {
                gr.blockType = bs.get(2);
                if (gr.blockType == 0) {
                    return -1;
                }
                gr.mixedBlockFlag = bs.get(1);
                gr.regionCount[0] = 7;
                gr.regionCount[1] = 255;
                if (gr.blockType == 2) {
                    scfsi &= 0xF0F;
                    if (gr.mixedBlockFlag == 0) {
                        gr.regionCount[0] = 8;
                        gr.sfbtab = SCF_SHORT[srIdx];
                        gr.nLongSfb = 0;
                        gr.nShortSfb = 39;
                    } else {
                        gr.sfbtab = SCF_MIXED[srIdx];
                        gr.nLongSfb = Mp3Decoder.testMpeg1(h) ? 8 : 6;
                        gr.nShortSfb = 30;
                    }
                }
                tables = bs.get(10);
                tables <<= 5;
                gr.subblockGain[0] = bs.get(3);
                gr.subblockGain[1] = bs.get(3);
                gr.subblockGain[2] = bs.get(3);
            } else {
                gr.blockType = 0;
                gr.mixedBlockFlag = 0;
                tables = bs.get(15);
                gr.regionCount[0] = bs.get(4);
                gr.regionCount[1] = bs.get(3);
                gr.regionCount[2] = 255;
            }
            gr.tableSelect[0] = tables >> 10;
            gr.tableSelect[1] = tables >> 5 & 0x1F;
            gr.tableSelect[2] = tables & 0x1F;
            gr.preflag = Mp3Decoder.testMpeg1(h) ? bs.get(1) : (gr.scalefacCompress >= 500 ? 1 : 0);
            gr.scalefacScale = bs.get(1);
            gr.count1Table = bs.get(1);
            gr.scfsi = scfsi >> 12 & 0xF;
            scfsi <<= 4;
            ++g;
        } while (--grCount != 0);
        if (partSum + bs.pos > bs.limit + mainDataBegin * 8) {
            return -1;
        }
        return mainDataBegin;
    }

    private static void l3ReadScalefactors(int[] scf, int[] istPos, int[] scfSize, int[] scfCount, int scfCountAt, Bits bitbuf, int scfsi) {
        int s = 0;
        int i = 0;
        while (i < 4 && scfCount[scfCountAt + i] != 0) {
            int cnt = scfCount[scfCountAt + i];
            if ((scfsi & 8) != 0) {
                System.arraycopy(istPos, s, scf, s, cnt);
            } else {
                int bits = scfSize[i];
                if (bits == 0) {
                    Arrays.fill(scf, s, s + cnt, 0);
                    Arrays.fill(istPos, s, s + cnt, 0);
                } else {
                    int maxScf = scfsi < 0 ? (1 << bits) - 1 : -1;
                    for (int k = 0; k < cnt; ++k) {
                        int v = bitbuf.get(bits);
                        istPos[s + k] = v == maxScf ? 255 : v;
                        scf[s + k] = v;
                    }
                }
            }
            s += cnt;
            ++i;
            scfsi *= 2;
        }
        scf[s + 2] = 0;
        scf[s + 1] = 0;
        scf[s] = 0;
    }

    private static float ldexpQ2(float y, int expQ2) {
        int e;
        do {
            e = Math.min(120, expQ2);
            y *= EXPFRAC[e & 3] * (float)(0x40000000 >> (e >> 2));
        } while ((expQ2 -= e) > 0);
        return y;
    }

    private void decodeScalefactors(int[] h, int[] ist, Bits bs, GrInfo gr, float[] out, int ch) {
        int[] partition = SCF_PARTITIONS[(gr.nShortSfb != 0 ? 1 : 0) + (gr.nLongSfb == 0 ? 1 : 0)];
        int partitionAt = 0;
        int scfShift = gr.scalefacScale + 1;
        int scfsi = gr.scfsi;
        if (Mp3Decoder.testMpeg1(h)) {
            int part = SCFC_DECODE[gr.scalefacCompress];
            this.scfSize[1] = this.scfSize[0] = part >> 2;
            this.scfSize[3] = this.scfSize[2] = part & 3;
        } else {
            int ist0 = Mp3Decoder.testIStereo(h) && ch != 0 ? 1 : 0;
            int sfc = gr.scalefacCompress >> ist0;
            int k = ist0 * 3 * 4;
            while (sfc >= 0) {
                int modprod = 1;
                for (int i = 3; i >= 0; --i) {
                    this.scfSize[i] = sfc / modprod % MOD[k + i];
                    modprod *= MOD[k + i];
                }
                sfc -= modprod;
                k += 4;
            }
            partitionAt = k;
            scfsi = -16;
        }
        Mp3Decoder.l3ReadScalefactors(this.iscf, ist, this.scfSize, partition, partitionAt, bs, scfsi);
        if (gr.nShortSfb != 0) {
            int sh = 3 - scfShift;
            for (int i = 0; i < gr.nShortSfb; i += 3) {
                this.iscf[gr.nLongSfb + i] = this.iscf[gr.nLongSfb + i] + (gr.subblockGain[0] << sh) & 0xFF;
                this.iscf[gr.nLongSfb + i + 1] = this.iscf[gr.nLongSfb + i + 1] + (gr.subblockGain[1] << sh) & 0xFF;
                this.iscf[gr.nLongSfb + i + 2] = this.iscf[gr.nLongSfb + i + 2] + (gr.subblockGain[2] << sh) & 0xFF;
            }
        } else if (gr.preflag != 0) {
            for (int i = 0; i < 10; ++i) {
                this.iscf[11 + i] = this.iscf[11 + i] + PREAMP[i] & 0xFF;
            }
        }
        int gainExp = gr.globalGain + -4 - 210 - (Mp3Decoder.isMsStereo(h) ? 2 : 0);
        float gain = Mp3Decoder.ldexpQ2(2048.0f, 44 - gainExp);
        for (int i = 0; i < gr.nLongSfb + gr.nShortSfb; ++i) {
            out[i] = Mp3Decoder.ldexpQ2(gain, this.iscf[i] << scfShift);
        }
    }

    private static float pow43(int x) {
        int mult = 256;
        if (x < 129) {
            return POW43[16 + x];
        }
        if (x < 1024) {
            mult = 16;
            x <<= 3;
        }
        int sign = 2 * x & 0x40;
        float frac = (float)((x & 0x3F) - sign) / (float)((x & 0xFFFFFFC0) + sign);
        return POW43[16 + (x + sign >> 6)] * (1.0f + frac * (1.3333334f + frac * 0.22222222f)) * (float)mult;
    }

    private int peek(int n) {
        return this.cache >>> 32 - n;
    }

    private void flush(int n) {
        this.cache <<= n;
        this.sh += n;
    }

    private void check() {
        while (this.sh >= 0) {
            this.cache |= this.hbs.byteAt(this.nextPtr++) << this.sh;
            this.sh -= 8;
        }
    }

    private void huffman(float[] dst, int d, Bits bs, GrInfo gr, float[] scf, int limit) {
        float one = 0.0f;
        int ireg = 0;
        int bigValCnt = gr.bigValues;
        int[] sfbTab = gr.sfbtab;
        int sfb = 0;
        int scfAt = 0;
        this.hbs = bs;
        this.nextPtr = bs.pos / 8;
        this.cache = (bs.byteAt(this.nextPtr) << 24 | bs.byteAt(this.nextPtr + 1) << 16 | bs.byteAt(this.nextPtr + 2) << 8 | bs.byteAt(this.nextPtr + 3)) << (bs.pos & 7);
        this.sh = (bs.pos & 7) - 8;
        this.nextPtr += 4;
        while (bigValCnt > 0) {
            int np;
            int tabNum = gr.tableSelect[ireg];
            int sfbCnt = gr.regionCount[ireg++];
            int codebook = TABINDEX[tabNum];
            int linbits = LINBITS[tabNum];
            do {
                np = sfbTab[sfb++] / 2;
                int pairs = Math.min(bigValCnt, np);
                one = scf[scfAt++];
                do {
                    int w = 5;
                    int leaf = TABS[codebook + this.peek(w)];
                    while (leaf < 0) {
                        this.flush(w);
                        w = leaf & 7;
                        leaf = TABS[codebook + this.peek(w) - (leaf >> 3)];
                    }
                    this.flush(leaf >> 8);
                    int j = 0;
                    while (j < 2) {
                        int lsb = leaf & 0xF;
                        if (linbits != 0 && lsb == 15) {
                            this.flush(linbits);
                            this.check();
                            dst[d] = one * Mp3Decoder.pow43(lsb += this.peek(linbits)) * (float)(this.cache < 0 ? -1 : 1);
                        } else {
                            dst[d] = POW43[16 + lsb - 16 * (this.cache >>> 31)] * one;
                        }
                        this.flush(lsb != 0 ? 1 : 0);
                        ++j;
                        ++d;
                        leaf >>= 4;
                    }
                    this.check();
                } while (--pairs != 0);
            } while ((bigValCnt -= np) > 0 && --sfbCnt >= 0);
        }
        int np = 1 - bigValCnt;
        while (true) {
            int[] count1;
            int leaf;
            if (((leaf = (count1 = gr.count1Table != 0 ? TAB33 : TAB32)[this.peek(4)]) & 8) == 0) {
                leaf = count1[(leaf >> 3) + (this.cache << 4 >>> 32 - (leaf & 3))];
            }
            this.flush(leaf & 7);
            if (this.nextPtr * 8 - 24 + this.sh > limit) break;
            if (--np == 0) {
                if ((np = sfbTab[sfb++] / 2) == 0) break;
                one = scf[scfAt++];
            }
            if ((leaf & 0x80) != 0) {
                dst[d] = this.cache < 0 ? -one : one;
                this.flush(1);
            }
            if ((leaf & 0x40) != 0) {
                dst[d + 1] = this.cache < 0 ? -one : one;
                this.flush(1);
            }
            if (--np == 0) {
                if ((np = sfbTab[sfb++] / 2) == 0) break;
                one = scf[scfAt++];
            }
            if ((leaf & 0x20) != 0) {
                dst[d + 2] = this.cache < 0 ? -one : one;
                this.flush(1);
            }
            if ((leaf & 0x10) != 0) {
                dst[d + 3] = this.cache < 0 ? -one : one;
                this.flush(1);
            }
            this.check();
            d += 4;
        }
        bs.pos = limit;
    }

    private static void midsideStereo(float[] buf, int left, int n) {
        int right = left + 576;
        for (int i = 0; i < n; ++i) {
            float a = buf[left + i];
            float b = buf[right + i];
            buf[left + i] = a + b;
            buf[right + i] = a - b;
        }
    }

    private static void intensityStereoBand(float[] buf, int left, int n, float kl, float kr) {
        for (int i = 0; i < n; ++i) {
            buf[left + i + 576] = buf[left + i] * kr;
            buf[left + i] = buf[left + i] * kl;
        }
    }

    private static void stereoTopBand(float[] buf, int right, int[] sfb, int nbands, int[] maxBand) {
        maxBand[2] = -1;
        maxBand[1] = -1;
        maxBand[0] = -1;
        for (int i = 0; i < nbands; ++i) {
            for (int k = 0; k < sfb[i]; k += 2) {
                if (buf[right + k] == 0.0f && buf[right + k + 1] == 0.0f) continue;
                maxBand[i % 3] = i;
                break;
            }
            right += sfb[i];
        }
    }

    private static void stereoProcess(float[] buf, int left, int[] ist, int[] sfb, int[] h, int[] maxBand, int mpeg2Sh) {
        int maxPos = Mp3Decoder.testMpeg1(h) ? 7 : 64;
        int i = 0;
        while (sfb[i] != 0) {
            int ipos = ist[i];
            if (i > maxBand[i % 3] && ipos < maxPos) {
                float kr;
                float kl;
                float s;
                float f = s = Mp3Decoder.testMsStereo(h) ? 1.4142135f : 1.0f;
                if (Mp3Decoder.testMpeg1(h)) {
                    kl = PAN[2 * ipos];
                    kr = PAN[2 * ipos + 1];
                } else {
                    kl = 1.0f;
                    kr = Mp3Decoder.ldexpQ2(1.0f, ipos + 1 >> 1 << mpeg2Sh);
                    if ((ipos & 1) != 0) {
                        kl = kr;
                        kr = 1.0f;
                    }
                }
                Mp3Decoder.intensityStereoBand(buf, left, sfb[i], kl * s, kr * s);
            } else if (Mp3Decoder.testMsStereo(h)) {
                Mp3Decoder.midsideStereo(buf, left, sfb[i]);
            }
            left += sfb[i];
            ++i;
        }
    }

    private void intensityStereo(float[] buf, int[] ist, int g, int[] h) {
        GrInfo gr = this.grInfo[g];
        int nSfb = gr.nLongSfb + gr.nShortSfb;
        int maxBlocks = gr.nShortSfb != 0 ? 3 : 1;
        Mp3Decoder.stereoTopBand(buf, 576, gr.sfbtab, nSfb, this.maxBand);
        if (gr.nLongSfb != 0) {
            this.maxBand[1] = this.maxBand[2] = Math.max(Math.max(this.maxBand[0], this.maxBand[1]), this.maxBand[2]);
            this.maxBand[0] = this.maxBand[2];
        }
        for (int i = 0; i < maxBlocks; ++i) {
            int defaultPos = Mp3Decoder.testMpeg1(h) ? 3 : 0;
            int itop = nSfb - maxBlocks + i;
            int prev = itop - maxBlocks;
            ist[itop] = this.maxBand[i] >= prev ? defaultPos : ist[prev];
        }
        Mp3Decoder.stereoProcess(buf, 0, ist, gr.sfbtab, h, this.maxBand, this.grInfo[g + 1].scalefacCompress & 1);
    }

    private static void reorder(float[] buf, int grbuf, float[] scratch, int[] sfb, int sfbAt) {
        int len;
        int src = grbuf;
        int dst = 0;
        while ((len = sfb[sfbAt]) != 0) {
            int i = 0;
            while (i < len) {
                scratch[dst++] = buf[src];
                scratch[dst++] = buf[src + len];
                scratch[dst++] = buf[src + 2 * len];
                ++i;
                ++src;
            }
            sfbAt += 3;
            src += 2 * len;
        }
        System.arraycopy(scratch, 0, buf, grbuf, dst);
    }

    private static void antialias(float[] buf, int g, int nbands) {
        while (nbands > 0) {
            for (int i = 0; i < 8; ++i) {
                float u = buf[g + 18 + i];
                float d = buf[g + 17 - i];
                buf[g + 18 + i] = u * AA[0][i] - d * AA[1][i];
                buf[g + 17 - i] = u * AA[1][i] + d * AA[0][i];
            }
            --nbands;
            g += 18;
        }
    }

    private static void dct3x9(float[] y) {
        float s0 = y[0];
        float s2 = y[2];
        float s4 = y[4];
        float s6 = y[6];
        float s8 = y[8];
        float t0 = s0 + s6 * 0.5f;
        s0 -= s6;
        float t4 = (s4 + s2) * 0.9396926f;
        float t2 = (s8 + s2) * 0.76604444f;
        s6 = (s4 - s8) * 0.17364818f;
        s4 += s8 - s2;
        s2 = s0 - s4 * 0.5f;
        y[4] = s4 + s0;
        s8 = t0 - t2 + s6;
        s0 = t0 - t4 + t2;
        s4 = t0 + t4 - s6;
        float s1 = y[1];
        float s3 = y[3];
        float s5 = y[5];
        float s7 = y[7];
        t0 = (s5 + s1) * 0.9848077f;
        t4 = (s5 - s7) * 0.34202015f;
        t2 = (s1 + s7) * 0.64278764f;
        s1 = (s1 - s5 - s7) * 0.8660254f;
        s5 = t0 - (s3 *= 0.8660254f) - t2;
        s7 = t4 - s3 - t0;
        s3 = t4 + s3 - t2;
        y[0] = s4 - s7;
        y[1] = s2 + s1;
        y[2] = s0 - s3;
        y[3] = s8 + s5;
        y[5] = s8 - s5;
        y[6] = s0 + s3;
        y[7] = s2 - s1;
        y[8] = s4 + s7;
    }

    private void imdct36(float[] buf, int g, float[] overlap, int o, float[] window, int nbands) {
        int j = 0;
        while (j < nbands) {
            int i;
            this.co[0] = -buf[g];
            this.si[0] = buf[g + 17];
            for (i = 0; i < 4; ++i) {
                this.si[8 - 2 * i] = buf[g + 4 * i + 1] - buf[g + 4 * i + 2];
                this.co[1 + 2 * i] = buf[g + 4 * i + 1] + buf[g + 4 * i + 2];
                this.si[7 - 2 * i] = buf[g + 4 * i + 4] - buf[g + 4 * i + 3];
                this.co[2 + 2 * i] = -(buf[g + 4 * i + 3] + buf[g + 4 * i + 4]);
            }
            Mp3Decoder.dct3x9(this.co);
            Mp3Decoder.dct3x9(this.si);
            this.si[1] = -this.si[1];
            this.si[3] = -this.si[3];
            this.si[5] = -this.si[5];
            this.si[7] = -this.si[7];
            for (i = 0; i < 9; ++i) {
                float ovl = overlap[o + i];
                float sum = this.co[i] * TWID9[9 + i] + this.si[i] * TWID9[i];
                overlap[o + i] = this.co[i] * TWID9[i] - this.si[i] * TWID9[9 + i];
                buf[g + i] = ovl * window[i] - sum * window[9 + i];
                buf[g + 17 - i] = ovl * window[9 + i] + sum * window[i];
            }
            ++j;
            g += 18;
            o += 9;
        }
    }

    private static void idct3(float x0, float x1, float x2, float[] dst) {
        float m1 = x1 * 0.8660254f;
        float a1 = x0 - x2 * 0.5f;
        dst[1] = x0 + x2;
        dst[0] = a1 + m1;
        dst[2] = a1 - m1;
    }

    private void imdct12(float[] x, int xi, float[] dstArr, int dst, float[] overlap, int o) {
        Mp3Decoder.idct3(-x[xi], x[xi + 6] + x[xi + 3], x[xi + 12] + x[xi + 9], this.co3);
        Mp3Decoder.idct3(x[xi + 15], x[xi + 12] - x[xi + 9], x[xi + 6] - x[xi + 3], this.si3);
        this.si3[1] = -this.si3[1];
        for (int i = 0; i < 3; ++i) {
            float ovl = overlap[o + i];
            float sum = this.co3[i] * TWID3[3 + i] + this.si3[i] * TWID3[i];
            overlap[o + i] = this.co3[i] * TWID3[i] - this.si3[i] * TWID3[3 + i];
            dstArr[dst + i] = ovl * TWID3[2 - i] - sum * TWID3[5 - i];
            dstArr[dst + 5 - i] = ovl * TWID3[5 - i] + sum * TWID3[2 - i];
        }
    }

    private void imdctShort(float[] buf, int g, float[] overlap, int o, int nbands) {
        while (nbands > 0) {
            System.arraycopy(buf, g, this.tmp18, 0, 18);
            System.arraycopy(overlap, o, buf, g, 6);
            this.imdct12(this.tmp18, 0, buf, g + 6, overlap, o + 6);
            this.imdct12(this.tmp18, 1, buf, g + 12, overlap, o + 6);
            this.imdct12(this.tmp18, 2, overlap, o, overlap, o + 6);
            --nbands;
            o += 9;
            g += 18;
        }
    }

    private static void changeSign(float[] buf, int g) {
        g += 18;
        int b = 0;
        while (b < 32) {
            for (int i = 1; i < 18; i += 2) {
                buf[g + i] = -buf[g + i];
            }
            b += 2;
            g += 36;
        }
    }

    private void imdctGr(float[] buf, int g, float[] overlap, int blockType, int nLongBands) {
        int o = 0;
        if (nLongBands != 0) {
            this.imdct36(buf, g, overlap, o, MDCT_WINDOW[0], nLongBands);
            g += 18 * nLongBands;
            o += 9 * nLongBands;
        }
        if (blockType == 2) {
            this.imdctShort(buf, g, overlap, o, 32 - nLongBands);
        } else {
            this.imdct36(buf, g, overlap, o, MDCT_WINDOW[blockType == 3 ? 1 : 0], 32 - nLongBands);
        }
    }

    private void saveReservoir() {
        int pos = (this.mainBits.pos + 7) / 8;
        int remains = this.mainBits.limit / 8 - pos;
        if (remains > 511) {
            pos += remains - 511;
            remains = 511;
        }
        if (remains > 0) {
            System.arraycopy(this.maindata, pos, this.reservBuf, 0, remains);
        }
        this.reserv = Math.max(0, remains);
    }

    private boolean restoreReservoir(int mainDataBegin) {
        int frameBytes = (this.frameBits.limit - this.frameBits.pos) / 8;
        int bytesHave = Math.min(this.reserv, mainDataBegin);
        System.arraycopy(this.reservBuf, Math.max(0, this.reserv - mainDataBegin), this.maindata, 0, bytesHave);
        int copy = Math.max(0, Math.min(frameBytes, this.maindata.length - 16 - bytesHave));
        System.arraycopy(this.frameBits.buf, this.frameBits.base + this.frameBits.pos / 8, this.maindata, bytesHave, copy);
        Arrays.fill(this.maindata, bytesHave + copy, Math.min(this.maindata.length, bytesHave + copy + 16), (byte)0);
        this.mainBits.init(this.maindata, 0, bytesHave + copy);
        return this.reserv >= mainDataBegin;
    }

    private void l3Decode(int[] h, int g, int nch) {
        int ch;
        for (ch = 0; ch < nch; ++ch) {
            int limit = this.mainBits.pos + this.grInfo[g + ch].partLength;
            this.decodeScalefactors(h, this.istPos[ch], this.mainBits, this.grInfo[g + ch], this.scf, ch);
            this.huffman(this.grbuf, ch * 576, this.mainBits, this.grInfo[g + ch], this.scf, limit);
        }
        if (Mp3Decoder.testIStereo(h)) {
            this.intensityStereo(this.grbuf, this.istPos[1], g, h);
        } else if (Mp3Decoder.isMsStereo(h)) {
            Mp3Decoder.midsideStereo(this.grbuf, 0, 576);
        }
        for (ch = 0; ch < nch; ++ch) {
            GrInfo gr = this.grInfo[g + ch];
            int aaBands = 31;
            int nLongBands = (gr.mixedBlockFlag != 0 ? 2 : 0) << (Mp3Decoder.getMySampleRate(h) == 2 ? 1 : 0);
            if (gr.nShortSfb != 0) {
                aaBands = nLongBands - 1;
                Mp3Decoder.reorder(this.grbuf, ch * 576 + nLongBands * 18, this.syn, gr.sfbtab, gr.nLongSfb);
            }
            Mp3Decoder.antialias(this.grbuf, ch * 576, aaBands);
            this.imdctGr(this.grbuf, ch * 576, this.mdctOverlap[ch], gr.blockType, nLongBands);
            Mp3Decoder.changeSign(this.grbuf, ch * 576);
        }
    }

    private void dctII(float[] buf, int g, int n) {
        for (int k = 0; k < n; ++k) {
            int i;
            int y = g + k;
            for (i = 0; i < 8; ++i) {
                float x0 = buf[y + i * 18];
                float x1 = buf[y + (15 - i) * 18];
                float x2 = buf[y + (16 + i) * 18];
                float x3 = buf[y + (31 - i) * 18];
                float t0 = x0 + x3;
                float t1 = x1 + x2;
                float t2 = (x1 - x2) * SEC[3 * i];
                float t3 = (x0 - x3) * SEC[3 * i + 1];
                this.t[0][i] = t0 + t1;
                this.t[1][i] = (t0 - t1) * SEC[3 * i + 2];
                this.t[2][i] = t3 + t2;
                this.t[3][i] = (t3 - t2) * SEC[3 * i + 2];
            }
            for (i = 0; i < 4; ++i) {
                float[] x = this.t[i];
                float x0 = x[0];
                float x1 = x[1];
                float x2 = x[2];
                float x3 = x[3];
                float x4 = x[4];
                float x5 = x[5];
                float x6 = x[6];
                float x7 = x[7];
                float xt = x0 - x7;
                x0 += x7;
                x7 = x1 - x6;
                x1 += x6;
                x6 = x2 - x5;
                x2 += x5;
                x5 = x3 - x4;
                x3 += x4;
                x4 = x0 - x3;
                x0 += x3;
                x3 = x1 - x2;
                x[0] = x0 + (x1 += x2);
                x[4] = (x0 - x1) * 0.70710677f;
                x5 += x6;
                x6 = (x6 + x7) * 0.70710677f;
                x3 = (x3 + x4) * 0.70710677f;
                x5 -= (x7 += xt) * 0.19891237f;
                x7 += x5 * 0.38268343f;
                x0 = xt - x6;
                x[1] = ((xt += x6) + x7) * 0.5097956f;
                x[2] = (x4 + x3) * 0.5411961f;
                x[3] = (x0 - (x5 -= x7 * 0.19891237f)) * 0.6013449f;
                x[5] = (x0 + x5) * 0.8999762f;
                x[6] = (x4 - x3) * 1.306563f;
                x[7] = (xt - x7) * 2.5629156f;
            }
            i = 0;
            while (i < 7) {
                buf[y] = this.t[0][i];
                buf[y + 18] = this.t[2][i] + this.t[3][i] + this.t[3][i + 1];
                buf[y + 36] = this.t[1][i] + this.t[1][i + 1];
                buf[y + 54] = this.t[2][i + 1] + this.t[3][i] + this.t[3][i + 1];
                ++i;
                y += 72;
            }
            buf[y] = this.t[0][7];
            buf[y + 18] = this.t[2][7] + this.t[3][7];
            buf[y + 36] = this.t[1][7];
            buf[y + 54] = this.t[3][7];
        }
    }

    private static void synthPair(float[] pcm, int p, int nch, float[] z, int zi) {
        float a = (z[zi + 896] - z[zi]) * 29.0f;
        a += (z[zi + 64] + z[zi + 832]) * 213.0f;
        a += (z[zi + 768] - z[zi + 128]) * 459.0f;
        a += (z[zi + 192] + z[zi + 704]) * 2037.0f;
        a += (z[zi + 640] - z[zi + 256]) * 5153.0f;
        a += (z[zi + 320] + z[zi + 576]) * 6574.0f;
        a += (z[zi + 512] - z[zi + 384]) * 37489.0f;
        pcm[p] = (a += z[zi + 448] * 75038.0f) * 3.0517578E-5f;
        a = z[(zi += 2) + 896] * 104.0f;
        a += z[zi + 768] * 1567.0f;
        a += z[zi + 640] * 9727.0f;
        a += z[zi + 512] * 64019.0f;
        a += z[zi + 384] * -9975.0f;
        a += z[zi + 256] * -45.0f;
        a += z[zi + 128] * 146.0f;
        pcm[p + 16 * nch] = (a += z[zi] * -5.0f) * 3.0517578E-5f;
    }

    private void synth(float[] buf, int xl, float[] pcm, int dstl, int nch, int lins) {
        int xr = xl + 576 * (nch - 1);
        int dstr = dstl + (nch - 1);
        int zlin = lins + 960;
        float[] z = this.syn;
        z[zlin + 60] = buf[xl + 288];
        z[zlin + 60 + 1] = buf[xr + 288];
        z[zlin + 60 + 2] = buf[xl];
        z[zlin + 60 + 3] = buf[xr];
        z[zlin + 124] = buf[xl + 1 + 288];
        z[zlin + 124 + 1] = buf[xr + 1 + 288];
        z[zlin + 124 + 2] = buf[xl + 1];
        z[zlin + 124 + 3] = buf[xr + 1];
        Mp3Decoder.synthPair(pcm, dstr, nch, z, lins + 60 + 1);
        Mp3Decoder.synthPair(pcm, dstr + 32 * nch, nch, z, lins + 60 + 64 + 1);
        Mp3Decoder.synthPair(pcm, dstl, nch, z, lins + 60);
        Mp3Decoder.synthPair(pcm, dstl + 32 * nch, nch, z, lins + 60 + 64);
        for (int i = 14; i >= 0; --i) {
            z[zlin + 4 * i] = buf[xl + 18 * (31 - i)];
            z[zlin + 4 * i + 1] = buf[xr + 18 * (31 - i)];
            z[zlin + 4 * i + 2] = buf[xl + 1 + 18 * (31 - i)];
            z[zlin + 4 * i + 3] = buf[xr + 1 + 18 * (31 - i)];
            z[zlin + 4 * (i + 16)] = buf[xl + 1 + 18 * (1 + i)];
            z[zlin + 4 * (i + 16) + 1] = buf[xr + 1 + 18 * (1 + i)];
            z[zlin + 4 * (i - 16) + 2] = buf[xl + 18 * (1 + i)];
            z[zlin + 4 * (i - 16) + 3] = buf[xr + 18 * (1 + i)];
            for (int k = 0; k < 8; ++k) {
                float w0 = WIN[(14 - i) * 16 + 2 * k];
                float w1 = WIN[(14 - i) * 16 + 2 * k + 1];
                int vz = zlin + 4 * i - k * 64;
                int vy = zlin + 4 * i - (15 - k) * 64;
                for (int j = 0; j < 4; ++j) {
                    float az;
                    float bz = z[vz + j] * w1 + z[vy + j] * w0;
                    float f = az = (k & 1) != 0 ? z[vy + j] * w1 - z[vz + j] * w0 : z[vz + j] * w0 - z[vy + j] * w1;
                    if (k == 0) {
                        this.b4[j] = bz;
                        this.a4[j] = az;
                        continue;
                    }
                    int n = j;
                    this.b4[n] = this.b4[n] + bz;
                    int n2 = j;
                    this.a4[n2] = this.a4[n2] + az;
                }
            }
            pcm[dstr + (15 - i) * nch] = this.a4[1] * 3.0517578E-5f;
            pcm[dstr + (17 + i) * nch] = this.b4[1] * 3.0517578E-5f;
            pcm[dstl + (15 - i) * nch] = this.a4[0] * 3.0517578E-5f;
            pcm[dstl + (17 + i) * nch] = this.b4[0] * 3.0517578E-5f;
            pcm[dstr + (47 - i) * nch] = this.a4[3] * 3.0517578E-5f;
            pcm[dstr + (49 + i) * nch] = this.b4[3] * 3.0517578E-5f;
            pcm[dstl + (47 - i) * nch] = this.a4[2] * 3.0517578E-5f;
            pcm[dstl + (49 + i) * nch] = this.b4[2] * 3.0517578E-5f;
        }
    }

    private void synthGranule(float[] buf, int nbands, int nch, float[] pcm, int p) {
        int i;
        for (i = 0; i < nch; ++i) {
            this.dctII(buf, 576 * i, nbands);
        }
        System.arraycopy(this.qmfState, 0, this.syn, 0, 960);
        for (i = 0; i < nbands; i += 2) {
            this.synth(buf, i, pcm, p + 32 * nch * i, nch, i * 64);
        }
        if (nch == 1) {
            for (i = 0; i < 960; i += 2) {
                this.qmfState[i] = this.syn[nbands * 64 + i];
            }
        } else {
            System.arraycopy(this.syn, nbands * 64, this.qmfState, 0, 960);
        }
    }

    private static final class Bits {
        byte[] buf;
        int base;
        int pos;
        int limit;

        private Bits() {
        }

        void init(byte[] data, int offset, int bytes) {
            this.buf = data;
            this.base = offset;
            this.pos = 0;
            this.limit = bytes * 8;
        }

        int byteAt(int index) {
            int i = this.base + index;
            return i >= 0 && i < this.buf.length && index < (this.limit >> 3) + 8 ? this.buf[i] & 0xFF : 0;
        }

        int get(int n) {
            int s = this.pos & 7;
            int shl = n + s;
            int p = this.pos >> 3;
            if ((this.pos += n) > this.limit) {
                return 0;
            }
            int next = this.byteAt(p++) & 255 >> s;
            int cache = 0;
            while ((shl -= 8) > 0) {
                cache |= next << shl;
                next = this.byteAt(p++);
            }
            return cache | next >>> -shl;
        }
    }

    private static final class GrInfo {
        int[] sfbtab;
        int partLength;
        int bigValues;
        int scalefacCompress;
        int globalGain;
        int blockType;
        int mixedBlockFlag;
        int nLongSfb;
        int nShortSfb;
        final int[] tableSelect = new int[3];
        final int[] regionCount = new int[3];
        final int[] subblockGain = new int[3];
        int preflag;
        int scalefacScale;
        int count1Table;
        int scfsi;

        private GrInfo() {
        }
    }

    private static final class ScaleInfo {
        final float[] scf = new float[192];
        int totalBands;
        int stereoBands;
        final int[] bitalloc = new int[64];
        final int[] scfcod = new int[64];

        private ScaleInfo() {
        }
    }
}

