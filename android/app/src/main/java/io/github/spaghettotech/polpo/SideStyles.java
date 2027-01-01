package io.github.spaghettotech.polpo;

import android.content.SharedPreferences;

/** The looks of the side screens; each one is a layout of its own. */
final class SideStyles {

    static final int MONTH = 0, DAY = 1, DAYS = 2, YEAR = 3;
    static final int GROUPS = 0, DECK = 1, TIMELINE = 2, MOSAIC = 3;
    static final int FOCUS = 0, TILES = 1, PROMPT = 2, POSTER = 3;
    static final int FORECAST = 0, SUN = 1, WEEK = 2, LANDSCAPE = 3;
    static final int CARDS = 0, INDEX = 1, JOURNAL = 2, READER = 3;

    static String key(int kind) {
        switch (kind) {
            case SideScreens.MUSIC:
                return SideMusicPage.KEY_STYLE;
            case SideScreens.NOTIFICATIONS:
                return "side_notifications_style";
            case SideScreens.SEARCH:
                return "side_search_style";
            case SideScreens.WEATHER:
                return "side_weather_style";
            case SideScreens.CALENDAR:
                return "side_calendar_style";
            default:
                return "side_notes_style";
        }
    }

    static String[] labels(int kind) {
        switch (kind) {
            case SideScreens.MUSIC:
                return MusicDeck.LABELS;
            case SideScreens.NOTIFICATIONS:
                return new String[] { "Groups", "Deck", "Timeline", "Mosaic" };
            case SideScreens.SEARCH:
                return new String[] { "Focus", "Tiles", "Prompt", "Poster" };
            case SideScreens.WEATHER:
                return new String[] { "Forecast", "Sun path", "Week", "Landscape" };
            case SideScreens.CALENDAR:
                return new String[] { "Month", "Day", "Week", "Date" };
            case SideScreens.NOTES:
                return new String[] { "Cards", "Index", "Journal", "Reader" };
            default:
                return new String[0];
        }
    }

    static String[] notes(int kind) {
        switch (kind) {
            case SideScreens.MUSIC:
                return MusicDeck.NOTES;
            case SideScreens.NOTIFICATIONS:
                return new String[] { "One card for each app, with its answers.",
                        "The newest in front, the others behind it.",
                        "The day in order of time, along a line.",
                        "One tile for each app, the newest one wide." };
            case SideScreens.SEARCH:
                return new String[] { "One large field, your sites near the thumb.",
                        "Your sites as large tiles.",
                        "A command line: words, an address or the number of a site.",
                        "Your sites in large type, the search near the thumb." };
            case SideScreens.WEATHER:
                return new String[] { "Large degrees, the curve of the hours and the days.",
                        "The sun where it stands in the sky now.",
                        "The days side by side.",
                        "A place under the present sky, all the measures below it." };
            case SideScreens.CALENDAR:
                return new String[] { "The month on frosted glass, a landscape behind it.",
                        "The hours of a day along a landscape.",
                        "A card with its own landscape for each day; one swipe, one day.",
                        "The date as a window on a landscape. Swipe it, or run along the year below." };
            case SideScreens.NOTES:
                return new String[] { "Two columns, the pinned notes first.",
                        "Archive cards with the date on the tab.",
                        "A diary by date, all text.",
                        "One note at a time, large; swipe the page or pick a name." };
            default:
                return new String[0];
        }
    }

    static int of(SharedPreferences prefs, int kind) {
        return Math.max(0, Math.min(labels(kind).length - 1, prefs.getInt(key(kind), 0)));
    }
}
