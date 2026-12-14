package com.barrowsgloves.route;

import java.util.ArrayList;
import java.util.List;

/**
 * The whole Barrows gloves route, loaded from route.json.
 * Plain fields so Gson can fill them without extra setup.
 */
public class Route
{
	public List<Section> sections = new ArrayList<>();

	/** A trip (quests between bank visits) or a training stop. */
	public static class Section
	{
		public String id;
		public String title;
		/** "trip" or "training" */
		public String kind;
		public String summary;
		public List<BankStop> banks = new ArrayList<>();
		public List<Step> steps = new ArrayList<>();

		public boolean isTraining()
		{
			return "training".equals(kind);
		}

		public String displayName()
		{
			return id + ": " + title;
		}
	}

	/** One withdraw list. */
	public static class BankStop
	{
		public String label;
		public List<ReqItem> items = new ArrayList<>();
	}

	/** An item to withdraw. names == null means "shown, not checked" (food, gear, runes...). */
	public static class ReqItem
	{
		public String label;
		public int qty = 1;
		public List<String> names;

		public boolean isTracked()
		{
			return names != null && !names.isEmpty();
		}

		/**
		 * Matches an in-game item name. Patterns: exact (case-insensitive),
		 * "*suffix" (e.g. "*pickaxe") or "prefix*" (e.g. "Antipoison*").
		 */
		public boolean matches(String itemName)
		{
			if (names == null || itemName == null)
			{
				return false;
			}
			String n = itemName.toLowerCase();
			for (String p : names)
			{
				String pat = p.toLowerCase();
				if (pat.startsWith("*"))
				{
					if (n.endsWith(pat.substring(1)))
					{
						return true;
					}
				}
				else if (pat.endsWith("*"))
				{
					if (n.startsWith(pat.substring(0, pat.length() - 1)))
					{
						return true;
					}
				}
				else if (n.equals(pat))
				{
					return true;
				}
			}
			return false;
		}
	}

	/** One numbered step. */
	public static class Step
	{
		public int n;
		public String where;
		public String text;
		public boolean bank;
		/** For bank steps: which BankStop of the section to take out next. */
		public Integer bankIndex;
		/** Training stops only: what to carry. */
		public String carry;
		public List<Criterion> criteria = new ArrayList<>();
	}

	/**
	 * Quest condition that ticks a step automatically.
	 * need: FINISHED (quest done), STARTED (in progress or done),
	 * PART (a middle step: auto-ticks once the quest is done, otherwise tick by hand).
	 */
	public static class Criterion
	{
		public String quest;
		public String need;
	}
}
