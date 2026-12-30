package io.github.spaghettotech.polpo;

import java.util.Locale;

/**
 * Astronomical Moon Phase Calculator.
 * Calculates exact lunar phase, age, illuminated fraction, and name
 * based on UTC timestamp and geographic position (adjusting for hemisphere).
 */
public class MoonPhaseCalculator {

    // Known New Moon reference epoch: 2000-01-06 18:14:00 UTC in Unix epoch ms
    private static final long REF_NEW_MOON_MS = 947182440000L;
    // Mean synodic month in milliseconds: 29.530588853 days
    private static final double SYNODIC_MONTH_MS = 29.530588853 * 86400000.0;

    public static class MoonData {
        public double phase;               // 0.0 to 1.0 (0 = New Moon, 0.5 = Full Moon)
        public double illuminatedFraction; // 0.0 to 1.0 (percentage of surface illuminated)
        public double moonAgeDays;         // Days into lunar cycle (0 to ~29.53)
        public String phaseName;           // Localized Italian name
        public String phaseNameEn;         // English name
        public boolean isWaxing;           // True if waxing (growing), false if waning
        public boolean isSouthern;         // True if southern hemisphere

        public String getFormattedIllumination() {
            return String.format(Locale.ENGLISH, "%.1f%%", illuminatedFraction * 100.0);
        }
    }

    public static MoonData calculate(long timestampMs, double latitude) {
        MoonData data = new MoonData();
        data.isSouthern = latitude < 0;

        long diff = timestampMs - REF_NEW_MOON_MS;
        double phase = (diff % SYNODIC_MONTH_MS) / SYNODIC_MONTH_MS;
        if (phase < 0) phase += 1.0;

        data.phase = phase;
        data.moonAgeDays = phase * 29.530588853;
        data.illuminatedFraction = (1.0 - Math.cos(phase * 2.0 * Math.PI)) / 2.0;
        data.isWaxing = phase < 0.5;

        // Determine phase name
        if (phase < 0.03 || phase >= 0.97) {
            data.phaseName = "Luna Nuova";
            data.phaseNameEn = "New Moon";
        } else if (phase < 0.22) {
            data.phaseName = "Luna Crescente";
            data.phaseNameEn = "Waxing Crescent";
        } else if (phase < 0.28) {
            data.phaseName = "Primo Quarto";
            data.phaseNameEn = "First Quarter";
        } else if (phase < 0.47) {
            data.phaseName = "Gibbosa Crescente";
            data.phaseNameEn = "Waxing Gibbous";
        } else if (phase < 0.53) {
            data.phaseName = "Luna Piena";
            data.phaseNameEn = "Full Moon";
        } else if (phase < 0.72) {
            data.phaseName = "Gibbosa Calante";
            data.phaseNameEn = "Waning Gibbous";
        } else if (phase < 0.78) {
            data.phaseName = "Ultimo Quarto";
            data.phaseNameEn = "Last Quarter";
        } else {
            data.phaseName = "Luna Calante";
            data.phaseNameEn = "Waning Crescent";
        }

        return data;
    }
}

