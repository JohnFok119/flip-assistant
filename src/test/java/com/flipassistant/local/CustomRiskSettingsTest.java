package com.flipassistant.local;

import com.flipassistant.engine.EngineDefaults;
import com.flipassistant.engine.Settings;
import com.flipassistant.model.AccountSuggestionPreferences;
import com.flipassistant.model.RiskLevel;
import org.junit.Test;

import java.util.Collections;
import java.util.Set;

import static org.junit.Assert.assertEquals;

/** The fourth risk level: Custom takes the player's three values, the other levels ignore them. */
public class CustomRiskSettingsTest {

    private static final Set<Integer> NONE = Collections.<Integer>emptySet();

    private static Settings settings(RiskLevel risk, Double share, Double stop, Long volume) {
        return EngineAdapterOverloads.buildSettings(5, risk, null, false, false, NONE, share, stop, volume, NONE);
    }

    @Test
    public void customUsesTheOverrides() {
        Settings s = settings(RiskLevel.CUSTOM, 27.0, 6.0, 40L);
        assertEquals(0.27, s.maxShare, 1e-12);
        assertEquals(0.06, s.stopLoss, 1e-12);
        assertEquals(40L, s.minHourlyVolume);
    }

    @Test
    public void customFallsBackToMediumForEmptyFields() {
        Settings none = settings(RiskLevel.CUSTOM, null, null, null);
        assertEquals(EngineDefaults.RISK_MAX_SHARE_MEDIUM, none.maxShare, 0.0);
        assertEquals(EngineDefaults.STOP_LOSS_MEDIUM, none.stopLoss, 0.0);
        assertEquals(EngineDefaults.MIN_HOURLY_VOLUME_MEDIUM, none.minHourlyVolume);

        // one field set, the other two fall back on their own
        Settings some = settings(RiskLevel.CUSTOM, 50.0, null, null);
        assertEquals(0.5, some.maxShare, 1e-12);
        assertEquals(EngineDefaults.STOP_LOSS_MEDIUM, some.stopLoss, 0.0);
        assertEquals(EngineDefaults.MIN_HOURLY_VOLUME_MEDIUM, some.minHourlyVolume);
    }

    @Test
    public void lowMediumAndHighIgnoreTheOverrides() {
        Settings low = settings(RiskLevel.LOW, 50.0, 9.0, 99L);
        assertEquals(EngineDefaults.RISK_MAX_SHARE_LOW, low.maxShare, 0.0);
        assertEquals(EngineDefaults.STOP_LOSS_LOW, low.stopLoss, 0.0);
        assertEquals(EngineDefaults.MIN_HOURLY_VOLUME_LOW, low.minHourlyVolume);

        Settings medium = settings(RiskLevel.MEDIUM, 50.0, 9.0, 99L);
        assertEquals(0.20, medium.maxShare, 0.0);
        assertEquals(0.05, medium.stopLoss, 0.0);
        assertEquals(20L, medium.minHourlyVolume);

        Settings high = settings(RiskLevel.HIGH, 50.0, 9.0, 99L);
        assertEquals(EngineDefaults.RISK_MAX_SHARE_HIGH, high.maxShare, 0.0);
        assertEquals(EngineDefaults.STOP_LOSS_HIGH, high.stopLoss, 0.0);
        assertEquals(EngineDefaults.MIN_HOURLY_VOLUME_HIGH, high.minHourlyVolume);
    }

    @Test
    public void levelDefaultsAreTenTwentyThirtyFivePercent() {
        assertEquals(0.10, EngineAdapter.maxShareFor(RiskLevel.LOW, 50.0), 1e-12);
        assertEquals(0.20, EngineAdapter.maxShareFor(RiskLevel.MEDIUM, 50.0), 1e-12);
        assertEquals(0.35, EngineAdapter.maxShareFor(RiskLevel.HIGH, 50.0), 1e-12);
        assertEquals(0.03, EngineAdapter.stopLossFor(RiskLevel.LOW, 9.0), 1e-12);
        assertEquals(0.05, EngineAdapter.stopLossFor(RiskLevel.MEDIUM, 9.0), 1e-12);
        assertEquals(0.08, EngineAdapter.stopLossFor(RiskLevel.HIGH, 9.0), 1e-12);
    }

    @Test
    public void shareAndStopLossForCustomFollowTheFields() {
        assertEquals(0.27, EngineAdapter.maxShareFor(RiskLevel.CUSTOM, 27.0), 1e-12);
        assertEquals(0.20, EngineAdapter.maxShareFor(RiskLevel.CUSTOM, null), 1e-12);
        assertEquals(0.06, EngineAdapter.stopLossFor(RiskLevel.CUSTOM, 6.0), 1e-12);
        assertEquals(0.05, EngineAdapter.stopLossFor(RiskLevel.CUSTOM, null), 1e-12);
    }

    @Test
    public void customIsAMappedRiskLevelAndTheOverridesStayInThePreferences() {
        assertEquals(com.flipassistant.engine.RiskLevel.CUSTOM, EngineAdapter.toEngineRisk(RiskLevel.CUSTOM));
        AccountSuggestionPreferences p = new AccountSuggestionPreferences();
        p.setRiskLevel(RiskLevel.CUSTOM);
        p.setMaxSharePercent(27.0);
        assertEquals(RiskLevel.CUSTOM, p.getRiskLevel());
        assertEquals(Double.valueOf(27.0), p.getMaxSharePercent());
    }
}
