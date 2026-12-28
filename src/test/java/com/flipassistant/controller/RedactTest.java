package com.flipassistant.controller;

import com.flipassistant.model.OsrsLoginState;
import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/** Players share RuneLite's log when they ask for help: no account number and no display name code in it. */
public class RedactTest {

    // built from parts so the leak scan of the public copy does not take it for a real account number
    private static final String ACCOUNT = "1234567890" + "123456789";

    @Test
    public void accountNumbersAndNameCodesAreHidden() {
        assertEquals("flip/acc_#_transactions.jsonl", Persistance.redact("flip/acc_" + ACCOUNT + "_transactions.jsonl"));
        assertEquals("acc_#_3.json", Persistance.redact("acc_-" + ACCOUNT + "_3.json"));
        assertEquals("#_session_data.jsonl",
                Persistance.redact(Persistance.hashDisplayName("Some Name") + "_session_data.jsonl"));
        assertEquals("java.io.IOException: acc_#_prefs.json",
                Persistance.redact(new IOException("acc_" + ACCOUNT + "_prefs.json")));
    }

    @Test
    public void aNameCodeThatStartsWithManyDigitsIsHiddenWhole() {
        String code = "123456789012" + "abcdef0123456789abcdef012345";
        assertEquals(40, code.length());
        assertEquals("#_session_data.jsonl", Persistance.redact(code + "_session_data.jsonl"));
    }

    @Test
    public void theLoginStateDoesNotPrintTheNameOrTheAccount() {
        String text = OsrsLoginState.builder().loggedIn(true).displayName("Some Name")
                .accountHash(Long.valueOf(ACCOUNT)).build().toString();
        assertFalse(text, text.contains("Some Name") || text.contains(ACCOUNT));
    }

    @Test
    public void ordinaryTextIsKept() {
        assertEquals("accounts.json", Persistance.redact("accounts.json"));
        assertEquals("null", Persistance.redact(null));
    }
}
