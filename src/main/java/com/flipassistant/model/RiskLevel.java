package com.flipassistant.model;

public enum RiskLevel
{
    HIGH,
    MEDIUM,
    LOW,
    /** The player's own max share, stop-loss and minimum volume; empty fields use Medium's values. */
    CUSTOM;

    public int protoInt()
    {
        switch (this)
        {
            case HIGH:
                return 1;
            case MEDIUM:
            case CUSTOM:
                return 2;
            case LOW:
                return 3;
            default:
                return 0;
        }
    }

    public String toApiValue()
    {
        return name().toLowerCase();
    }
}
