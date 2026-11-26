package com.flipassistant.ui.flipsdialog;

import com.flipassistant.model.SortDirection;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public class FilterSortUtilTest {

    private static final Map<String, Comparator<Integer>> COMPARATORS =
            Collections.singletonMap("Profit", Comparator.<Integer>naturalOrder());

    @Test
    public void descendingPutsTheBiggestFirst() {
        List<Integer> rows = new ArrayList<>(Arrays.asList(5, 30, 10));
        FilterSortUtil.sort(rows, COMPARATORS, "Profit", SortDirection.DESC);
        assertEquals(Arrays.asList(30, 10, 5), rows);
    }

    @Test
    public void ascendingPutsTheSmallestFirst() {
        List<Integer> rows = new ArrayList<>(Arrays.asList(5, 30, 10));
        FilterSortUtil.sort(rows, COMPARATORS, "Profit", SortDirection.ASC);
        assertEquals(Arrays.asList(5, 10, 30), rows);
    }
}
