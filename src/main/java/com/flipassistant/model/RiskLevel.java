package com.flipassistant.model;

public enum RiskLevel
{
    HIGH,
    MEDIUM,
    LOW,
    /** The player's own max share, stop-loss and minimum volume; empty fields use Medium's values. */
    CUSTOM;
}
