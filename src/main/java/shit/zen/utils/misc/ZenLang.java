package shit.zen.utils.misc;

import net.minecraft.client.resources.language.I18n;

/**
 * Display-name lookup for everything the client draws: module names, category tabs, setting labels and
 * short UI strings.
 *
 * <p>The English string itself is the translation key, so no separate key namespace has to be invented
 * and a missing entry simply falls back to English.
 *
 * <p>Two sources are consulted, in this order:
 * <ol>
 *     <li>{@link ZenLangZh} - the Simplified-Chinese dictionary compiled into the client, so the UI is
 *     Chinese even when the player's Minecraft language is English (a resource-pack-only route would
 *     quietly fall back to English there);</li>
 *     <li>{@code assets/zen/lang/zh_cn.json} through {@link I18n} - the usual resource-pack path, which
 *     also picks up any language the player selects in Minecraft.</li>
 * </ol>
 *
 * <p>Internal identifiers are never translated: module names still key config files, commands and the
 * {@code ./toggle} lookups. Only the drawing/print paths go through here.
 */
public final class ZenLang {
    /**
     * When {@code true} the bundled Chinese dictionary wins over the player's Minecraft language, which
     * is what this build ships with. Flip it to {@code false} to follow the game language instead.
     */
    public static final boolean PREFER_CHINESE = true;

    private ZenLang() {
    }

    /** @return localised label for {@code english}, or {@code english} itself when untranslated. */
    public static String t(String english) {
        if (english == null || english.isEmpty()) {
            return english;
        }
        if (PREFER_CHINESE) {
            String chinese = ZenLangZh.get(english);
            if (chinese != null) {
                return chinese;
            }
        }
        return I18n.get(english);
    }

    /** Same as {@link #t(String)} but allows {@code %s} placeholders in the translation. */
    public static String t(String key, Object... args) {
        String pattern = t(key);
        if (args == null || args.length == 0 || pattern == null) {
            return pattern;
        }
        try {
            return String.format(pattern, args);
        } catch (RuntimeException exception) {
            return pattern;
        }
    }

    /** Localised label for a module, by its stable English name. */
    public static String module(String englishName) {
        return t(englishName);
    }

    /** Localised label for a setting, by its stable English name. */
    public static String setting(String englishName) {
        return t(englishName);
    }

    /** Localised label for a category tab. */
    public static String category(String englishName) {
        return t(englishName);
    }

    /** Whether this string has a translation (used by the module search box). */
    public static boolean has(String english) {
        if (english == null || english.isEmpty()) {
            return false;
        }
        return ZenLangZh.contains(english) || I18n.exists(english);
    }
}
