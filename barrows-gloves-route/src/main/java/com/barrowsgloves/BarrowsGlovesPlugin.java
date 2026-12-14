package com.barrowsgloves;

import com.barrowsgloves.route.Route;
import com.barrowsgloves.route.RouteTracker;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@PluginDescriptor(
	name = "Barrows Gloves Route",
	description = "Trip-by-trip multi-quest route to Barrows gloves: withdraw lists, bank highlights and auto-ticking steps",
	tags = {"quest", "rfd", "recipe for disaster", "barrows gloves", "route"}
)
public class BarrowsGlovesPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(BarrowsGlovesPlugin.class);
	static final String KEY_MANUAL = "manualTicks";
	static final String KEY_PINNED = "pinnedSection";
	private static final int QUEST_REFRESH_TICKS = 5;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private BarrowsGlovesConfig config;

	@Inject
	private Gson gson;

	@Inject
	private BankHighlightOverlay bankOverlay;

	private BarrowsGlovesPanel panel;
	private NavigationButton navButton;

	private RouteTracker tracker;

	/** Written on the client thread, read on the Swing and render threads. */
	private volatile Map<String, RouteTracker.QuestProgress> questStates = Collections.emptyMap();
	private volatile Map<String, Integer> skillLevels = Collections.emptyMap();
	private volatile Map<String, Integer> heldByName = Collections.emptyMap();
	private volatile Set<Integer> bankHighlightIds = Collections.emptySet();
	private volatile int questPoints = -1;

	private int tickCounter;
	private final Map<Integer, String> nameCache = new HashMap<>();

	@Provides
	BarrowsGlovesConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BarrowsGlovesConfig.class);
	}

	@Override
	protected void startUp()
	{
		tracker = new RouteTracker(loadRoute());
		tracker.setQuestLookup(q -> questStates.getOrDefault(q, RouteTracker.QuestProgress.UNKNOWN));
		tracker.setSkillLookup(s -> skillLevels.getOrDefault(s, -1));
		tracker.setManualTicks(loadManualTicks());

		panel = new BarrowsGlovesPanel(this);
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Barrows Gloves Route")
			.icon(icon)
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		overlayManager.add(bankOverlay);

		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				refreshQuestsAndSkills();
				refreshHeldItems();
			}
		});
		refreshPanel();
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(bankOverlay);
		clientToolbar.removeNavigation(navButton);
		panel = null;
		navButton = null;
		nameCache.clear();
	}

	private List<Route.Section> loadRoute()
	{
		try (InputStream in = BarrowsGlovesPlugin.class.getResourceAsStream("route.json"))
		{
			if (in == null)
			{
				throw new IllegalStateException("route.json missing");
			}
			Route.Section[] arr = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Route.Section[].class);
			return Arrays.asList(arr);
		}
		catch (Exception e)
		{
			log.error("Could not load the Barrows gloves route", e);
			return Collections.emptyList();
		}
	}

	// ---------------------------------------------------------------- events

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGGED_IN)
		{
			// Manual ticks are saved per account
			tracker.setManualTicks(loadManualTicks());
			tickCounter = QUEST_REFRESH_TICKS; // refresh on the next tick
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (++tickCounter >= QUEST_REFRESH_TICKS)
		{
			tickCounter = 0;
			refreshQuestsAndSkills();
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		int id = e.getContainerId();
		if (id == InventoryID.INV || id == InventoryID.WORN)
		{
			refreshHeldItems();
		}
		else if (id == InventoryID.BANK)
		{
			refreshBankHighlights(e.getItemContainer());
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed e)
	{
		if (e.getGroupId() != InterfaceID.BANKMAIN || !config.warnOnBankClose())
		{
			return;
		}
		Route.BankStop stop = activeBankStop();
		if (stop == null)
		{
			return;
		}
		List<Route.ReqItem> missing = RouteTracker.missing(stop, heldByName);
		if (missing.isEmpty())
		{
			return;
		}
		String list = missing.stream()
			.map(it -> it.qty > 1 ? it.qty + " x " + it.label : it.label)
			.collect(Collectors.joining(", "));
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "",
			"<col=ff9040>Barrows gloves route:</col> still missing for " + stop.label + ": " + list, null);
	}

	// --------------------------------------------------------- state refresh

	/** Client thread only. */
	private void refreshQuestsAndSkills()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		Map<String, RouteTracker.QuestProgress> states = new HashMap<>();
		for (String name : tracker.allQuests())
		{
			states.put(name, readQuest(name));
		}
		Map<String, Integer> levels = new HashMap<>();
		for (Skill s : Skill.values())
		{
			levels.put(s.getName(), client.getRealSkillLevel(s));
		}
		int qp = client.getVarpValue(VarPlayerID.QP);

		boolean changed = !states.equals(questStates) || !levels.equals(skillLevels) || qp != questPoints;
		questStates = states;
		skillLevels = levels;
		questPoints = qp;
		if (changed)
		{
			ItemContainer bank = client.getItemContainer(InventoryID.BANK);
			if (bank != null)
			{
				refreshBankHighlights(bank);
			}
			refreshPanel();
		}
	}

	private RouteTracker.QuestProgress readQuest(String enumName)
	{
		Quest quest;
		try
		{
			quest = Quest.valueOf(enumName);
		}
		catch (IllegalArgumentException ex)
		{
			// Quest not known to this RuneLite version: steps fall back to hand ticks
			return RouteTracker.QuestProgress.UNKNOWN;
		}
		QuestState st = quest.getState(client);
		switch (st)
		{
			case FINISHED:
				return RouteTracker.QuestProgress.FINISHED;
			case IN_PROGRESS:
				return RouteTracker.QuestProgress.IN_PROGRESS;
			default:
				return RouteTracker.QuestProgress.NOT_STARTED;
		}
	}

	/** Client thread only. */
	private void refreshHeldItems()
	{
		Map<String, Integer> held = new HashMap<>();
		addItems(held, client.getItemContainer(InventoryID.INV));
		addItems(held, client.getItemContainer(InventoryID.WORN));
		heldByName = held;
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		if (bank != null)
		{
			refreshBankHighlights(bank);
		}
		refreshPanel();
	}

	private void addItems(Map<String, Integer> held, ItemContainer container)
	{
		if (container == null)
		{
			return;
		}
		for (Item item : container.getItems())
		{
			if (item.getId() <= 0 || item.getQuantity() <= 0)
			{
				continue;
			}
			ItemComposition comp = itemManager.getItemComposition(item.getId());
			if (comp.getNote() != -1)
			{
				continue; // noted items don't count as "in hand"
			}
			held.merge(comp.getName(), item.getQuantity(), Integer::sum);
		}
	}

	/** Client thread only. Works out which bank item ids to outline. */
	private void refreshBankHighlights(ItemContainer bank)
	{
		Route.BankStop stop = activeBankStop();
		if (stop == null || bank == null)
		{
			bankHighlightIds = Collections.emptySet();
			return;
		}
		List<Route.ReqItem> missing = RouteTracker.missing(stop, heldByName);
		Set<Integer> ids = new HashSet<>();
		for (Item item : bank.getItems())
		{
			int id = item.getId();
			if (id <= 0)
			{
				continue;
			}
			String name = nameCache.computeIfAbsent(id, i -> itemManager.getItemComposition(i).getName());
			for (Route.ReqItem req : missing)
			{
				if (req.matches(name))
				{
					ids.add(id);
					break;
				}
			}
		}
		bankHighlightIds = ids;
	}

	// ----------------------------------------------------- panel/overlay API

	RouteTracker getTracker()
	{
		return tracker;
	}

	BarrowsGlovesConfig getConfig()
	{
		return config;
	}

	Map<String, Integer> getHeldByName()
	{
		return heldByName;
	}

	Set<Integer> getBankHighlightIds()
	{
		return bankHighlightIds;
	}

	int getQuestPoints()
	{
		return questPoints;
	}

	boolean isLoggedIn()
	{
		return client.getGameState() == GameState.LOGGED_IN;
	}

	/** Section shown in the panel: pinned by the user, otherwise the first unfinished one. */
	int shownSectionIndex()
	{
		int pinned = getPinned();
		int count = tracker.getSections().size();
		if (pinned >= 0 && pinned < count)
		{
			return pinned;
		}
		return tracker.currentSectionIndex();
	}

	Route.Section shownSection()
	{
		List<Route.Section> secs = tracker.getSections();
		return secs.isEmpty() ? null : secs.get(shownSectionIndex());
	}

	Route.BankStop activeBankStop()
	{
		Route.Section s = shownSection();
		if (s == null)
		{
			return null;
		}
		int i = tracker.activeBankIndex(s);
		return i < 0 ? null : s.banks.get(i);
	}

	int getPinned()
	{
		String v = configManager.getConfiguration(BarrowsGlovesConfig.GROUP, KEY_PINNED);
		try
		{
			return v == null ? -1 : Integer.parseInt(v);
		}
		catch (NumberFormatException ex)
		{
			return -1;
		}
	}

	void setPinned(int index)
	{
		if (index < 0)
		{
			configManager.unsetConfiguration(BarrowsGlovesConfig.GROUP, KEY_PINNED);
		}
		else
		{
			configManager.setConfiguration(BarrowsGlovesConfig.GROUP, KEY_PINNED, String.valueOf(index));
		}
		afterUserChange();
	}

	void toggleManual(Route.Section section, Route.Step step)
	{
		Set<String> ticks = loadManualTicks();
		String key = RouteTracker.stepKey(section, step);
		if (!ticks.remove(key))
		{
			ticks.add(key);
		}
		configManager.setRSProfileConfiguration(BarrowsGlovesConfig.GROUP, KEY_MANUAL, String.join(";", ticks));
		tracker.setManualTicks(ticks);
		afterUserChange();
	}

	boolean isManuallyTicked(Route.Section section, Route.Step step)
	{
		return loadManualTicks().contains(RouteTracker.stepKey(section, step));
	}

	private Set<String> loadManualTicks()
	{
		String v = configManager.getRSProfileConfiguration(BarrowsGlovesConfig.GROUP, KEY_MANUAL);
		Set<String> out = new HashSet<>();
		if (v != null && !v.isEmpty())
		{
			out.addAll(Arrays.asList(v.split(";")));
		}
		return out;
	}

	private void afterUserChange()
	{
		clientThread.invokeLater(() ->
		{
			ItemContainer bank = client.getItemContainer(InventoryID.BANK);
			if (bank != null)
			{
				refreshBankHighlights(bank);
			}
		});
		refreshPanel();
	}

	private void refreshPanel()
	{
		BarrowsGlovesPanel p = panel;
		if (p != null)
		{
			SwingUtilities.invokeLater(p::rebuild);
		}
	}
}
