package com.flipassistant.local;

/**
 * Decides when the held quantities are reconciled against the bank. A bank change event asks for it, and so does the
 * first game tick on which the bank is available for an account (the bank can already be loaded when no change event
 * reaches the plugin, for example after the plugin is reloaded), so the check never depends on the event alone.
 */
public final class ReconcileTrigger {

    private boolean due;
    private Long doneForAccount;

    /** A bank container change was seen. */
    public synchronized void bankChanged() {
        due = true;
    }

    /** Call once per game tick; true when the reconcile should run now. */
    public synchronized boolean shouldRun(boolean bankAvailable, long accountHash) {
        if (!bankAvailable || !LocalTradeTracker.isUsableAccount(accountHash)) {
            return false;
        }
        if (due || doneForAccount == null || doneForAccount != accountHash) {
            due = false;
            doneForAccount = accountHash;
            return true;
        }
        return false;
    }
}
