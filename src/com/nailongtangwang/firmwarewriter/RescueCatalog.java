package com.nailongtangwang.firmwarewriter;





public final class RescueCatalog {
    public static final class Entry {
        public final String model;
        public final String codeHint;
        public final String disAsset;
        public final String disSha;
        public final String tftAsset;
        public final String tftSha;
        public final String rescueAsset;
        public final String rescueSha;

        Entry(String model, String codeHint,
              String disAsset, String disSha,
              String tftAsset, String tftSha,
              String rescueAsset, String rescueSha) {
            this.model = model;
            this.codeHint = codeHint;
            this.disAsset = disAsset;
            this.disSha = disSha;
            this.tftAsset = tftAsset;
            this.tftSha = tftSha;
            this.rescueAsset = rescueAsset;
            this.rescueSha = rescueSha;
        }

        public boolean hasTft() { return tftAsset != null && !tftAsset.isEmpty(); }
        public boolean hasRescue() { return rescueAsset != null && !rescueAsset.isEmpty(); }
    }

    private static final String MZ3_TFT = "MZ3_30_TFT_v607_stock.bin";
    private static final String MZ3_TFT_SHA = "3b5a729d2f7977b278bd0588fa9f93934cd593255ccc00df68ff369f127c4034";

    public static final Entry[] MODELS = {
            new Entry("MzMIX 2024", "0WDA",
                    "DIS_WMDLB25FKA0960_v601_blueEncrypt.bin",
                    "7b1fe3e991e46bd17ae0f5bfd817efcaa00b94a4c895b58752c1e3742321e6f5",
                    "TFT_Z019CYX25E8C8297_v341_blueEncrypt.bin",
                    "6610f143cc2c11b0ede7815db923e775f0751aea42653995b7eb063c02583bfa",
                    null, null),
            new Entry("MZ3 30 / 闪骑", "4LDA / 4LDB",
                    "MZ3_30_original.bin",
                    "05ce8df3d7e987291254e627da1e5dcac31f27fdbb03bb125ce5d23c099cd1ac",
                    MZ3_TFT, MZ3_TFT_SHA, null, null),
            new Entry("MZMAX 2025", "2PDA",
                    "MZMIX25_stock.bin",
                    "10c06f9fb2fafeeefa9d6b5b5f2a23a571afa5b0392d961de9343c7299b835fe",
                    MZ3_TFT, MZ3_TFT_SHA, null, null),
            new Entry("FZ330", "36DC",
                    "FZ330_DIS_61358_stock.bin",
                    "87b9c481a582a1d8f7ee98728470778fda569b98ef75d44415e075ffdbc2d86d",
                    MZ3_TFT, MZ3_TFT_SHA, null, null),
            new Entry("Fz3 110", "36DB",
                    "FZ3_110_DIS_v14_1_11_stock.bin",
                    "6517df9504977b51fd071415f57978ce337fef766abdae7f0cdf4d25277c25d4",
                    MZ3_TFT, MZ3_TFT_SHA, null, null),
            new Entry("Mmax2 110P", "2PDA / 1RDA / 1RDF",
                    "MMAX2_110P_stock.bin",
                    "412b037f2ddc043316cfb90625535be7cca685c630ff4b65d0d29f38c536d28c",
                    null, null, null, null),
            new Entry("MMax110MK2", "2VDA",
                    "MMAX110_MK2_stock.bin",
                    "ebfda3f868fcdd394e24c63cf28a8d69da78b1d9cd8ca5d5e1b7e5a50c9cbb86",
                    null, null, null, null),
            new Entry("MZ MIX 25", "2PDE / 2PDD",
                    "MZMIX25_stock.bin",
                    "10c06f9fb2fafeeefa9d6b5b5f2a23a571afa5b0392d961de9343c7299b835fe",
                    null, null, null, null),
            new Entry("F2z 110", "（型号匹配以 NinebotDebug 为准）",
                    "F2Z_DIS_v865_stock.bin",
                    "67550fb0783ce6d202b0437d656d4a0c5049b34d567785166303061c66bea9d4",
                    "F2Z_110MAX_TFT_v342.bin",
                    "65973f1858607d63f0a0f2e98580fcb1f835e1afc5280c5bcfcae788775acfc1",
                    "F2Z_DIS_v865_rescue.bin",
                    "3737f0a709b95820035c4f44ec458784eaab8545e5068dded0aa653a5baf72c9"),
            new Entry("F2z 110 Max", "0KDK",
                    "F2Z_110MAX_DIS_2401_stock.bin",
                    "d75f06bab03a5d5c774066b00f5dfb3878c66dee5dfe8e1d795459dbad4740f2",
                    null, null, null, null),
            new Entry("Cz90", "0MDA",
                    "CZ90_DIS_v1323_stock.bin",
                    "9d214c1871fc2f4217e8e72eb7333d0ec6d1dfb6f70e89661e22c0fe2106c88d",
                    null, null, null, null),
            new Entry("NZMIX", "手动选择",
                    "NZMIX_DIS_v314_stock.bin",
                    "3ac421aebd2fadc6026a8daa559b51108f7b76c91d9940c55c7da5866c98d380",
                    null, null, null, null),
            new Entry("F90M / Fz110 / 老款 FZMix", "N9DF / N9DP",
                    "F90M_DIS_v2_5_11_stock.bin",
                    "f81b55eac73154d1d172dd04fd499adad5d2af99d95bb5639476117db5721e17",
                    null, null, null, null),
            new Entry("VZ MIX", "手动选择",
                    "VZMIX_DIS_v3_2_7_stock.bin",
                    "c6fec3c61b19a26b4b8e0c13e858a9d1d9ef21780ac816309944a8869b08734c",
                    null, null, null, null),
            new Entry("MZ1 30", "手动选择",
                    "MZ1_30_DIS_v2_0_4_stock.bin",
                    "01f9ae9a0d97ad2ec249cd91a7e3d6f72966a82d85221165a961a26fa35de80b",
                    null, null, null, null),
    };

    private RescueCatalog() {}

    public static String rescueAssetName(Entry entry) {
        return "rescue/" + entry.rescueAsset;
    }

    public static String disAssetName(Entry entry) {
        return "rescue/" + entry.disAsset;
    }

    public static String tftAssetName(Entry entry) {
        return entry.hasTft() ? "rescue/" + entry.tftAsset : null;
    }
}
