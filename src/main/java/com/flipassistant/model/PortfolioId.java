package com.flipassistant.model;

public final class PortfolioId {

    public static final int COFLIP_PORTFOLIO = 0;
    public static final int PERSONAL_PORTFOLIO = 1;

    private PortfolioId() {}

    public static boolean isInPortfolio(int portfolioId) {
        return portfolioId == COFLIP_PORTFOLIO || portfolioId == PERSONAL_PORTFOLIO;
    }
}
