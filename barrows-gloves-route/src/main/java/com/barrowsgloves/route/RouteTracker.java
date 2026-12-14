package com.barrowsgloves.route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Works out what's done and what's next. Pure logic with no RuneLite types,
 * so it can be unit tested. The plugin feeds it quest states, skill levels,
 * hand-ticked steps and the items you're holding.
 */
public class RouteTracker
{
	/** Quest progress as the tracker sees it. */
	public enum QuestProgress
	{
		NOT_STARTED, IN_PROGRESS, FINISHED, UNKNOWN
	}

	/** Matches training targets such as "Firemaking 10→30" or "Agility 1->30". */
	private static final Pattern SKILL_TARGET = Pattern.compile(
		"(Attack|Strength|Defence|Ranged|Prayer|Magic|Runecraft|Construction|Hitpoints|Agility|Herblore|Thieving|Crafting|Fletching|Slayer|Hunter|Mining|Smithing|Fishing|Cooking|Firemaking|Woodcutting|Farming|Sailing)\\s+\\d+\\s*(?:→|->)\\s*(\\d+)");

	private final List<Route.Section> sections;

	private Function<String, QuestProgress> questLookup = q -> QuestProgress.UNKNOWN;
	private ToIntFunction<String> skillLookup = s -> -1;
	private Set<String> manualTicks = new HashSet<>();

	public RouteTracker(List<Route.Section> sections)
	{
		this.sections = sections;
	}

	public List<Route.Section> getSections()
	{
		return Collections.unmodifiableList(sections);
	}

	public void setQuestLookup(Function<String, QuestProgress> questLookup)
	{
		this.questLookup = questLookup;
	}

	/** Returns the real level for a skill name like "Agility", or -1 if unknown. */
	public void setSkillLookup(ToIntFunction<String> skillLookup)
	{
		this.skillLookup = skillLookup;
	}

	public void setManualTicks(Set<String> manualTicks)
	{
		this.manualTicks = manualTicks;
	}

	public static String stepKey(Route.Section section, Route.Step step)
	{
		return section.id + "|" + step.n;
	}

	/** Every quest the route checks. */
	public Set<String> allQuests()
	{
		Set<String> out = new HashSet<>();
		for (Route.Section s : sections)
		{
			for (Route.Step st : s.steps)
			{
				for (Route.Criterion c : st.criteria)
				{
					out.add(c.quest);
				}
			}
		}
		return out;
	}

	/** True when the game state alone says the step is done (no hand tick needed). */
	public boolean isAutoComplete(Route.Section section, Route.Step step)
	{
		if (!step.criteria.isEmpty())
		{
			for (Route.Criterion c : step.criteria)
			{
				QuestProgress p = questLookup.apply(c.quest);
				switch (c.need)
				{
					case "STARTED":
						if (p != QuestProgress.IN_PROGRESS && p != QuestProgress.FINISHED)
						{
							return false;
						}
						break;
					case "FINISHED":
					case "PART":
					default:
						if (p != QuestProgress.FINISHED)
						{
							return false;
						}
				}
			}
			return true;
		}
		if (section.isTraining())
		{
			Matcher m = SKILL_TARGET.matcher(step.text == null ? "" : step.text);
			boolean any = false;
			while (m.find())
			{
				any = true;
				int have = skillLookup.applyAsInt(m.group(1));
				if (have < Integer.parseInt(m.group(2)))
				{
					return false;
				}
			}
			return any;
		}
		return false;
	}

	public boolean isComplete(Route.Section section, Route.Step step)
	{
		return manualTicks.contains(stepKey(section, step)) || isAutoComplete(section, step);
	}

	public boolean isComplete(Route.Section section)
	{
		for (Route.Step st : section.steps)
		{
			if (!isComplete(section, st))
			{
				return false;
			}
		}
		return true;
	}

	/** Index of the first section with anything left to do, or the last one when all are done. */
	public int currentSectionIndex()
	{
		for (int i = 0; i < sections.size(); i++)
		{
			if (!isComplete(sections.get(i)))
			{
				return i;
			}
		}
		return sections.size() - 1;
	}

	/** First unfinished step in a section, or null. */
	public Route.Step nextStep(Route.Section section)
	{
		for (Route.Step st : section.steps)
		{
			if (!isComplete(section, st))
			{
				return st;
			}
		}
		return null;
	}

	/**
	 * Which withdraw list applies now: the one taken at the last bank step
	 * before the first unfinished step, counting that step if it is itself a bank step.
	 */
	public int activeBankIndex(Route.Section section)
	{
		if (section.banks.isEmpty())
		{
			return -1;
		}
		int active = 0;
		for (Route.Step st : section.steps)
		{
			boolean done = isComplete(section, st);
			if (st.bank && st.bankIndex != null)
			{
				if (done)
				{
					active = st.bankIndex;
				}
				else
				{
					return st.bankIndex;
				}
			}
			if (!done)
			{
				break;
			}
		}
		return Math.min(active, section.banks.size() - 1);
	}

	/** How many of an item you hold, summed over every item name that matches. */
	public static int countHeld(Route.ReqItem item, Map<String, Integer> heldByName)
	{
		int total = 0;
		for (Map.Entry<String, Integer> e : heldByName.entrySet())
		{
			if (item.matches(e.getKey()))
			{
				total += e.getValue();
			}
		}
		return total;
	}

	/** Tracked items in a bank stop that you don't hold enough of. */
	public static List<Route.ReqItem> missing(Route.BankStop stop, Map<String, Integer> heldByName)
	{
		List<Route.ReqItem> out = new ArrayList<>();
		for (Route.ReqItem it : stop.items)
		{
			if (it.isTracked() && countHeld(it, heldByName) < it.qty)
			{
				out.add(it);
			}
		}
		return out;
	}

	/** Number of steps done across the whole route, for the progress line. */
	public int[] overallProgress()
	{
		int done = 0;
		int total = 0;
		for (Route.Section s : sections)
		{
			for (Route.Step st : s.steps)
			{
				total++;
				if (isComplete(s, st))
				{
					done++;
				}
			}
		}
		return new int[]{done, total};
	}
}
