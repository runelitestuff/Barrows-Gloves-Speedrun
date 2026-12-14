package com.barrowsgloves;

import com.barrowsgloves.route.Route;
import com.barrowsgloves.route.RouteTracker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.Border;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** Sidebar: current trip, withdraw lists and numbered steps. Swing thread only. */
class BarrowsGlovesPanel extends PluginPanel
{
	private static final int TEXT_WIDTH = 140;
	private static final Color DONE = ColorScheme.PROGRESS_COMPLETE_COLOR;
	private static final Color MISSING = ColorScheme.PROGRESS_ERROR_COLOR;
	private static final Color MUTED = ColorScheme.LIGHT_GRAY_COLOR;
	private static final Color ACCENT = ColorScheme.BRAND_ORANGE;

	private final BarrowsGlovesPlugin plugin;
	private final JPanel content = new JPanel();

	BarrowsGlovesPanel(BarrowsGlovesPlugin plugin)
	{
		this.plugin = plugin;
		setLayout(new BorderLayout());
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		add(content, BorderLayout.NORTH);
		rebuild();
	}

	void rebuild()
	{
		content.removeAll();
		RouteTracker tracker = plugin.getTracker();
		if (tracker == null || tracker.getSections().isEmpty())
		{
			content.add(text("Route data failed to load.", MISSING, false));
			revalidate();
			repaint();
			return;
		}

		JLabel title = new JLabel("Barrows Gloves Route");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		content.add(left(title));

		int[] prog = tracker.overallProgress();
		String status;
		if (plugin.isLoggedIn())
		{
			int qp = plugin.getQuestPoints();
			status = (qp >= 0 ? "Quest points " + qp + " / 175 · " : "") + "steps " + prog[0] + " / " + prog[1];
		}
		else
		{
			status = "Log in to track quests and items. Steps " + prog[0] + " / " + prog[1];
		}
		content.add(text(status, MUTED, false));
		content.add(Box.createVerticalStrut(6));
		content.add(navRow(tracker));
		content.add(Box.createVerticalStrut(8));

		Route.Section section = plugin.shownSection();
		if (section == null)
		{
			revalidate();
			repaint();
			return;
		}
		boolean sectionDone = tracker.isComplete(section);
		content.add(text("<b>" + esc(section.displayName()) + "</b>" + (sectionDone ? " ✓" : ""), sectionDone ? DONE : Color.WHITE, true));
		if (section.summary != null && !section.summary.isEmpty())
		{
			content.add(text(esc(section.summary), MUTED, true));
		}
		content.add(Box.createVerticalStrut(8));

		if (!section.banks.isEmpty())
		{
			int active = tracker.activeBankIndex(section);
			for (int i = 0; i < section.banks.size(); i++)
			{
				content.add(bankBox(section.banks.get(i), i == active));
				content.add(Box.createVerticalStrut(6));
			}
		}

		content.add(heading("Steps"));
		Route.Step next = tracker.nextStep(section);
		for (Route.Step step : section.steps)
		{
			content.add(stepRow(tracker, section, step, step == next));
			content.add(Box.createVerticalStrut(3));
		}
		revalidate();
		repaint();
	}

	private JPanel navRow(RouteTracker tracker)
	{
		int shown = plugin.shownSectionIndex();
		int count = tracker.getSections().size();
		boolean pinned = plugin.getPinned() >= 0;

		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(ColorScheme.DARK_GRAY_COLOR);
		JButton prev = new JButton("<");
		prev.setToolTipText("Previous trip");
		prev.setEnabled(shown > 0);
		prev.addActionListener(e -> plugin.setPinned(shown - 1));
		JButton auto = new JButton(pinned ? "Current" : "Auto");
		auto.setToolTipText(pinned ? "Jump back to the trip you're on" : "Following your progress automatically");
		auto.setEnabled(pinned);
		auto.addActionListener(e -> plugin.setPinned(-1));
		JButton nextBtn = new JButton(">");
		nextBtn.setToolTipText("Next trip");
		nextBtn.setEnabled(shown < count - 1);
		nextBtn.addActionListener(e -> plugin.setPinned(shown + 1));
		row.add(prev, BorderLayout.WEST);
		row.add(auto, BorderLayout.CENTER);
		row.add(nextBtn, BorderLayout.EAST);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
		return row;
	}

	private JPanel bankBox(Route.BankStop stop, boolean active)
	{
		JPanel box = new JPanel();
		box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		Border edge = BorderFactory.createMatteBorder(0, 3, 0, 0, active ? ACCENT : ColorScheme.MEDIUM_GRAY_COLOR);
		box.setBorder(BorderFactory.createCompoundBorder(edge, BorderFactory.createEmptyBorder(4, 6, 4, 4)));
		box.setAlignmentX(Component.LEFT_ALIGNMENT);

		box.add(text("<b>" + esc(stop.label) + "</b>" + (active ? " ← now" : ""), active ? ACCENT : MUTED, true));
		if (!active)
		{
			StringBuilder tip = new StringBuilder("<html>");
			for (Route.ReqItem item : stop.items)
			{
				tip.append(esc((item.qty > 1 ? item.qty + " x " : "") + item.label)).append("<br>");
			}
			box.setToolTipText(tip.append("</html>").toString());
			box.add(text(stop.items.size() + " lines, hover to preview", MUTED, true));
			return box;
		}
		Map<String, Integer> held = plugin.getHeldByName();
		boolean live = active && plugin.isLoggedIn();
		for (Route.ReqItem item : stop.items)
		{
			String qty = item.qty > 1 ? item.qty + " x " : "";
			Color c;
			String suffix = "";
			if (!item.isTracked())
			{
				c = MUTED;
			}
			else if (live)
			{
				int have = RouteTracker.countHeld(item, held);
				c = have >= item.qty ? DONE : MISSING;
				suffix = "  (" + Math.min(have, 99999) + "/" + item.qty + ")";
			}
			else
			{
				c = active ? Color.WHITE : MUTED;
			}
			box.add(text("• " + esc(qty + item.label) + suffix, c, true));
		}
		if (live)
		{
			List<Route.ReqItem> missing = RouteTracker.missing(stop, held);
			box.add(text(missing.isEmpty() ? "All checked items in hand." : missing.size() + " item(s) still to withdraw. Grey items aren't checked.", missing.isEmpty() ? DONE : MUTED, true));
		}
		return box;
	}

	private JPanel stepRow(RouteTracker tracker, Route.Section section, Route.Step step, boolean isNext)
	{
		boolean auto = tracker.isAutoComplete(section, step);
		boolean done = auto || plugin.isManuallyTicked(section, step);

		StringBuilder html = new StringBuilder();
		html.append("<b>").append(step.n).append(".</b> ");
		if (step.bank)
		{
			html.append("<b>BANK</b> ");
		}
		if (step.where != null && !step.where.isEmpty() && !step.bank)
		{
			html.append("<i>").append(esc(step.where)).append("</i><br>");
		}
		else if (step.where != null && step.where.startsWith("Bank,"))
		{
			html.append("<i>").append(esc(step.where.substring(5).trim())).append("</i><br>");
		}
		html.append(esc(step.text));
		if (step.carry != null && !step.carry.isEmpty())
		{
			html.append("<br><i>Carry: ").append(esc(step.carry)).append("</i>");
		}

		JCheckBox box = new JCheckBox("<html><div style='width:" + TEXT_WIDTH + "px'>" + html + "</div></html>");
		box.setSelected(done);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.setForeground(done ? MUTED : Color.WHITE);
		box.setBackground(isNext ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARK_GRAY_COLOR);
		if (auto)
		{
			box.setEnabled(false);
			box.setToolTipText("Ticked automatically from your quest log or skill levels");
		}
		else
		{
			box.setToolTipText(step.criteria.isEmpty() ? "Tick when done" : "Ticks itself when the quest updates; you can also tick it by hand");
			box.addActionListener(e -> plugin.toggleManual(section, step));
		}

		JPanel row = new JPanel(new BorderLayout());
		row.setBackground(box.getBackground());
		row.setBorder(isNext ? BorderFactory.createMatteBorder(0, 3, 0, 0, ACCENT) : BorderFactory.createEmptyBorder(0, 3, 0, 0));
		row.add(box, BorderLayout.CENTER);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		return row;
	}

	private static JLabel heading(String s)
	{
		JLabel l = new JLabel(s);
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(Color.WHITE);
		l.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		return l;
	}

	private static JLabel text(String html, Color color, boolean small)
	{
		JLabel l = new JLabel("<html><div style='width:" + (TEXT_WIDTH + 15) + "px'>" + html + "</div></html>");
		l.setForeground(color);
		l.setFont(small ? FontManager.getRunescapeSmallFont() : FontManager.getRunescapeFont());
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		return l;
	}

	private static JPanel left(Component c)
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setBackground(ColorScheme.DARK_GRAY_COLOR);
		p.add(c, BorderLayout.WEST);
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	private static String esc(String s)
	{
		if (s == null)
		{
			return "";
		}
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
