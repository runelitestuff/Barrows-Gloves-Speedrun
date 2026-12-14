package com.barrowsgloves;

import com.barrowsgloves.route.Route;
import com.barrowsgloves.route.RouteTracker;
import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RouteDataTest
{
	private List<Route.Section> sections;

	@Before
	public void load() throws Exception
	{
		Route.Section[] arr = new Gson().fromJson(
			new InputStreamReader(BarrowsGlovesPlugin.class.getResourceAsStream("route.json"), StandardCharsets.UTF_8),
			Route.Section[].class);
		sections = Arrays.asList(arr);
	}

	@Test
	public void loadsEveryTripAndTrainingStop()
	{
		assertEquals(31, sections.size());
		assertEquals("Trip 1", sections.get(0).id);
		assertEquals("Trip 20", sections.get(sections.size() - 1).id);
	}

	@Test
	public void everyQuestIsKnownToRuneLite()
	{
		for (Route.Section s : sections)
		{
			for (Route.Step st : s.steps)
			{
				for (Route.Criterion c : st.criteria)
				{
					assertNotNull(c.quest, net.runelite.api.Quest.valueOf(c.quest));
				}
			}
		}
	}

	@Test
	public void everyQuestFinishesExactlyOnce()
	{
		Map<String, Integer> finishes = new HashMap<>();
		Set<String> all = new HashSet<>();
		for (Route.Section s : sections)
		{
			for (Route.Step st : s.steps)
			{
				for (Route.Criterion c : st.criteria)
				{
					all.add(c.quest);
					if ("FINISHED".equals(c.need))
					{
						finishes.merge(c.quest, 1, Integer::sum);
					}
				}
			}
		}
		assertEquals(104, all.size());
		for (String q : all)
		{
			int n = finishes.getOrDefault(q, 0);
			if (q.equals("LEGENDS_QUEST"))
			{
				assertEquals("Legends' Quest is only started", 0, n);
			}
			else
			{
				assertEquals(q, 1, n);
			}
		}
	}

	@Test
	public void bankStepsPointAtRealWithdrawLists()
	{
		for (Route.Section s : sections)
		{
			for (Route.Step st : s.steps)
			{
				if (st.bankIndex != null)
				{
					assertTrue(s.id + " step " + st.n, st.bankIndex >= 0 && st.bankIndex < s.banks.size());
				}
			}
		}
	}

	@Test
	public void itemPatternsMatchInGameNames()
	{
		Route.ReqItem pick = new Route.ReqItem();
		pick.names = Arrays.asList("*pickaxe", "Pickaxe");
		assertTrue(pick.matches("Rune pickaxe"));
		Route.ReqItem axe = new Route.ReqItem();
		axe.names = Arrays.asList("* axe", "Axe");
		assertTrue(axe.matches("Adamant axe"));
		assertFalse(axe.matches("Rune pickaxe"));
		Route.ReqItem anti = new Route.ReqItem();
		anti.names = Arrays.asList("Antipoison*");
		assertTrue(anti.matches("Antipoison(3)"));
	}

	@Test
	public void trackerFollowsQuestProgress()
	{
		RouteTracker t = new RouteTracker(sections);
		Map<String, RouteTracker.QuestProgress> states = new HashMap<>();
		t.setQuestLookup(q -> states.getOrDefault(q, RouteTracker.QuestProgress.NOT_STARTED));
		t.setManualTicks(new HashSet<>());
		assertEquals(0, t.currentSectionIndex());
		Route.Section trip1 = sections.get(0);
		assertEquals(1, t.nextStep(trip1).n);
		assertEquals(0, t.activeBankIndex(trip1));

		states.put("COOKS_ASSISTANT", RouteTracker.QuestProgress.FINISHED);
		states.put("SHEEP_SHEARER", RouteTracker.QuestProgress.FINISHED);
		// step 3 is a bank step: the next withdraw list (1b) becomes active
		assertEquals(3, t.nextStep(trip1).n);
		assertEquals(1, t.activeBankIndex(trip1));

		Set<String> ticks = new HashSet<>();
		ticks.add(RouteTracker.stepKey(trip1, trip1.steps.get(2)));
		t.setManualTicks(ticks);
		assertEquals(4, t.nextStep(trip1).n);
		assertEquals(1, t.activeBankIndex(trip1));
	}

	@Test
	public void trainingStopsTickFromSkillLevels()
	{
		RouteTracker t = new RouteTracker(sections);
		t.setManualTicks(new HashSet<>());
		Route.Section stop1 = sections.stream().filter(s -> s.id.equals("Training stop 1")).findFirst().get();
		t.setSkillLookup(s -> s.equals("Firemaking") ? 30 : 1);
		assertTrue(t.isAutoComplete(stop1, stop1.steps.get(0)));
		assertFalse(t.isAutoComplete(stop1, stop1.steps.get(1)));
	}

	@Test
	public void missingListOnlyChecksTrackedItems()
	{
		Route.BankStop b = sections.get(0).banks.get(0);
		Map<String, Integer> held = new HashMap<>();
		held.put("Ball of wool", 20);
		held.put("Egg", 1);
		List<Route.ReqItem> miss = RouteTracker.missing(b, held);
		assertEquals(2, miss.size());
	}
}
