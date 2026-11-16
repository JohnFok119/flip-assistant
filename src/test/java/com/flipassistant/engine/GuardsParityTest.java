package com.flipassistant.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

/** Runs the G1 to G7 cases of the fixture shared with the Python reference. */
public class GuardsParityTest
{
	private static Double num(JsonObject o, String key)
	{
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? null : e.getAsDouble();
	}

	@Test
	public void sharedFixtureMatches() throws Exception
	{
		JsonArray cases;
		try (InputStream in = GuardsParityTest.class.getResourceAsStream("/guards/cases.json"))
		{
			assertNotNull(in);
			cases = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
		}
		int g1 = 0;
		int g2 = 0;
		int g3 = 0;
		int g4 = 0;
		int g5 = 0;
		int g6 = 0;
		int g7 = 0;
		for (JsonElement el : cases)
		{
			JsonObject c = el.getAsJsonObject();
			String guard = c.get("guard").getAsString();
			JsonObject in = c.getAsJsonObject("inputs");
			JsonObject exp = c.getAsJsonObject("expected");
			String name = guard + ": " + c.get("name").getAsString();
			if (guard.equals("G1"))
			{
				g1++;
				assertEquals(name, exp.get("verdict").getAsString(),
					Guards.g1SafetyBuffer(num(in, "netMarginPct"), num(in, "spreadNoisePct")).label());
			}
			else if (guard.equals("G3"))
			{
				g3++;
				assertEquals(name, exp.get("verdict").getAsString(), Guards.g3Trend(num(in, "trend7dPct")).label());
			}
			else if (guard.equals("G4"))
			{
				g4++;
				Double buy = num(in, "buyPrice");
				Double alch = num(in, "highAlch");
				Double nat = num(in, "natureInstabuy");
				assertEquals(name, exp.get("verdict").getAsString(), Guards.g4AlchFloor(
					buy == null ? null : buy.longValue(), alch == null ? null : alch.intValue(),
					nat == null ? null : nat.longValue(), num(in, "natureTrend7dPct")).label());
			}
			else if (guard.equals("G5"))
			{
				g5++;
				Double np = num(in, "newPrice");
				Double ab = num(in, "avgBuy");
				Double id = num(in, "itemId");
				JsonElement r = in.get("reason");
				assertEquals(name, exp.get("verdict").getAsString(), Guards.g5NoRepriceBelowCost(
					np == null ? null : np.longValue(), ab == null ? null : ab.longValue(),
					id == null ? null : id.intValue(), r == null || r.isJsonNull() ? null : r.getAsString()).label());
			}
			else if (guard.equals("G6"))
			{
				g6++;
				Double buy = num(in, "buyPrice");
				Double guide = num(in, "guidePrice");
				assertEquals(name, exp.get("verdict").getAsString(), Guards.g6GuidePrice(
					buy == null ? null : buy.longValue(), guide == null ? null : guide.longValue()).label());
			}
			else if (guard.equals("G7"))
			{
				g7++;
				assertEquals(name, exp.get("verdict").getAsString(), Guards.g7FillOdds(num(in, "p")).label());
			}
			else if (guard.equals("G2"))
			{
				g2++;
				Guards.SizeResult r = Guards.g2SizeByMargin(num(in, "netMarginPct"));
				assertEquals(name, exp.get("verdict").getAsString(), r.verdict.label());
				Double f = num(exp, "factor");
				if (f == null)
				{
					assertNull(name, r.factor);
				}
				else
				{
					assertNotNull(name, r.factor);
					assertEquals(name, f, r.factor, 1e-9);
				}
			}
		}
		assertTrue("G1 cases ran: " + g1, g1 >= 5);
		assertTrue("G2 cases ran: " + g2, g2 >= 5);
		assertTrue("G3 cases ran: " + g3, g3 >= 5);
		assertTrue("G4 cases ran: " + g4, g4 >= 5);
		assertTrue("G5 cases ran: " + g5, g5 >= 5);
		assertTrue("G6 cases ran: " + g6, g6 >= 5);
		assertTrue("G7 cases ran: " + g7, g7 >= 5);
	}
}
