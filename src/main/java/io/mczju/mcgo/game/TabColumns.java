package io.mczju.mcgo.game;

/**
 * Tab 列对齐（纯函数）。
 *
 * <p>为什么需要：{@code playerListName} 是一行拼接文本，名字长短不一就会让后面的数字歪掉。
 * 按「半角宽度」补空格（中文/全角按 2 算）能对齐得差不多——客户端字体是比例字体，
 * 做不到像素级完美，但同一行里的数字列会稳定在同一位置附近。
 */
public final class TabColumns {

    /** 分数列宽（半角）。 */
    public static final int SCORE_WIDTH = 4;
    /** 排名列宽（含 #）。 */
    public static final int RANK_WIDTH = 4;

    private TabColumns() {
    }

    /** 文本的半角显示宽度：CJK / 全角标点算 2，其余算 1。 */
    public static int displayWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            width += isWide(c) ? 2 : 1;
        }
        return width;
    }

    /** 给名字补空格到指定半角宽度；超长不截断（截断交给客户端）。 */
    public static String padName(String name, int width) {
        String safe = name == null ? "" : name;
        int pad = Math.max(0, width - displayWidth(safe));
        return safe + " ".repeat(pad);
    }

    /** 右对齐的数字（补前导空格）。 */
    public static String number(int value, int width) {
        String text = String.valueOf(value);
        int pad = Math.max(0, width - text.length());
        return " ".repeat(pad) + text;
    }

    /** 右对齐的排名（# 前缀）。 */
    public static String rank(int value) {
        String text = "#" + value;
        int pad = Math.max(0, RANK_WIDTH - text.length());
        return " ".repeat(pad) + text;
    }

    private static boolean isWide(char c) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || block == Character.UnicodeBlock.HANGUL_SYLLABLES
                || block == Character.UnicodeBlock.HIRAGANA
                || block == Character.UnicodeBlock.KATAKANA;
    }
}
