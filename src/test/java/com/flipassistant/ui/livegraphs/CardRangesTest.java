package com.flipassistant.ui.livegraphs;

import com.flipassistant.ui.SidePanelGraph.Range;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class CardRangesTest {

    @Test
    public void everyCardStartsOnTheDefaultRange() {
        CardRanges r = new CardRanges();
        assertEquals(Range.HOURS_6, r.get(4151));
        assertEquals(Range.HOURS_6, r.get(11840));
    }

    @Test
    public void setAll_appliesToEveryCardAndToCardsAddedLater() {
        CardRanges r = new CardRanges();
        r.setAll(Range.DAYS_7);
        assertEquals(Range.DAYS_7, r.get(4151));
        assertEquals(Range.DAYS_7, r.get(11840));
        assertEquals(Range.DAYS_7, r.getAll());
    }

    @Test
    public void aCardsOwnChoice_doesNotChangeTheOtherCards() {
        CardRanges r = new CardRanges();
        r.setAll(Range.HOURS_24);
        r.set(4151, Range.HOUR_1);
        assertEquals(Range.HOUR_1, r.get(4151));
        assertEquals(Range.HOURS_24, r.get(11840));
        assertEquals(Range.HOURS_24, r.getAll());
    }

    @Test
    public void setAll_replacesTheCardsOwnChoices() {
        CardRanges r = new CardRanges();
        r.set(4151, Range.HOUR_1);
        r.setAll(Range.HOURS_6);
        assertEquals(Range.HOURS_6, r.get(4151));
    }
}
