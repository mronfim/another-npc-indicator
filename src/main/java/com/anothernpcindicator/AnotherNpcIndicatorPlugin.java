package com.anothernpcindicator;

import com.google.inject.Provides;
import java.awt.Color;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.NpcChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;

@PluginDescriptor(
	name = "Another NPC Indicator",
	description = "Group and share NPC highlights with independently colored tiles, shapes and outlines",
	tags = {"highlight", "npc", "outline"}
)
public class AnotherNpcIndicatorPlugin extends Plugin
{
	@Inject private Client client;
	@Inject private ClientThread clientThread;
	@Inject private ConfigManager config;
	@Inject private AnotherNpcIndicatorConfig settings;
	@Inject private NameOutlines storage;
	@Inject private HighlightShare sharing;
	@Inject private NameOutlineOverlay overlay;
	@Inject private OverlayManager overlayManager;
	@Inject private ClientToolbar toolbar;
	@Inject private ColorPickerManager colorPickers;

	private final AtomicBoolean reloadQueued = new AtomicBoolean();
	private final AtomicLong configRevision = new AtomicLong();
	private final AtomicReference<Runnable> pendingPanelUpdate = new AtomicReference<>();
	private String savingAppearanceKey;
	private ImportJob pendingImport;
	private boolean writingImport;
	private final SpawnTracker spawns = new SpawnTracker();
	private final Set<NPC> recheckAfterUpdate = Collections.newSetFromMap(new IdentityHashMap<>());
	private boolean sceneChanged;
	private WorldPoint lastPlayerLocation;
	private Map<String, NameOutlines.Rule> rules = Collections.emptyMap();
	private final Set<String> tagOrder = new LinkedHashSet<>();
	private NpcDirectory directory;
	private final ArrayDeque<PreviewRequest> previewRequests = new ArrayDeque<>();
	private long loadedProfile;
	private volatile HighlightsPanel panel;
	private NavigationButton navigation;
	private boolean sidebarIconVisible;

	void editorClosed(HighlightsPanel source)
	{
		if (panel == source) updateSidebarIcon();
	}

	@Provides
	AnotherNpcIndicatorConfig provideConfig(ConfigManager manager)
	{
		return manager.getConfig(AnotherNpcIndicatorConfig.class);
	}

	@Override
	protected void startUp()
	{
		panel = new HighlightsPanel(this, colorPickers, sharing);
		panel.pauseUpdates();
		updatePreviewSetting();
		navigation = NavigationButton.builder()
			.tooltip("Another NPC Indicator")
			.icon(ImageUtil.loadImageResource(getClass(), "sidebar.png"))
			.panel(panel)
			.build();
		updateSidebarIcon();
		overlayManager.add(overlay);
		requestReload();
	}

	@Override
	protected void shutDown()
	{
		HighlightsPanel oldPanel = panel;
		panel = null;
		pendingPanelUpdate.set(null);
		oldPanel.shutDown();
		updateSidebarIcon();
		overlayManager.remove(overlay);
		clientThread.invoke(() ->
		{
			rules = Collections.emptyMap();
			tagOrder.clear();
			spawns.clear();
			recheckAfterUpdate.clear();
			lastPlayerLocation = null;
			sceneChanged = false;
			directory = null;
			previewRequests.clear();
			pendingImport = null;
			overlay.matches.clear();
		});
	}

	private void updateSidebarIcon()
	{
		boolean visible = panel != null && settings.showSidebarIcon();
		if (visible == sidebarIconVisible) return;
		sidebarIconVisible = visible;
		if (visible) toolbar.addNavigation(navigation);
		else toolbar.removeNavigation(navigation);
	}

	private void updatePreviewSetting()
	{
		if (panel != null) panel.setPreviewsEnabled(settings.showNpcPreviews());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!NameOutlines.GROUP.equals(event.getGroup()))
		{
			return;
		}
		if (AnotherNpcIndicatorConfig.SHOW_SIDEBAR_ICON.equals(event.getKey()))
		{
			SwingUtilities.invokeLater(this::updateSidebarIcon);
			return;
		}
		if (AnotherNpcIndicatorConfig.SHOW_NPC_PREVIEWS.equals(event.getKey()))
		{
			SwingUtilities.invokeLater(this::updatePreviewSetting);
			return;
		}
		// ConfigManager posts these events synchronously. Publish the combined snapshot once.
		if (client.isClientThread() && writingImport && (event.getKey().startsWith(NameOutlines.PREFIX)
			|| NameOutlines.GROUPS_KEY.equals(event.getKey()) || NameOutlines.ORDER_KEY.equals(event.getKey()))) return;
		if (NameOutlines.ORDER_KEY.equals(event.getKey()))
		{
			configRevision.incrementAndGet();
			clientThread.invokeLater(() ->
			{
				if (!isCurrentProfile(loadedProfile)) return;
				restoreTagOrder();
				refreshPanel();
			});
			return;
		}
		configRevision.incrementAndGet();
		if (event.getKey().startsWith(NameOutlines.PREFIX))
		{
			// Local appearance edits already changed the live rule used by every matched actor.
			if (client.isClientThread() && event.getKey().equals(savingAppearanceKey)) return;
			requestReload();
		}
		else
		{
			clientThread.invokeLater(() ->
			{
				if (isCurrentProfile(loadedProfile))
				{
					if (NameOutlines.GROUPS_KEY.equals(event.getKey()))
					{
						overlay.groups = storage.loadGroups();
					}
					else
					{
						updateRenderSettings();
					}
					refreshPanel();
				}
			});
		}
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged event)
	{
		SwingUtilities.invokeLater(() ->
		{
			updateSidebarIcon();
			updatePreviewSetting();
		});
		configRevision.incrementAndGet();
		requestReload();
	}

	private void requestReload()
	{
		if (reloadQueued.compareAndSet(false, true))
		{
			clientThread.invokeLater(() ->
			{
				reloadQueued.set(false);
				if (panel == null)
				{
					return;
				}
				long profile = config.getProfile().getId();
				if (loadedProfile != profile)
				{
					spawns.clear();
				}
				loadedProfile = profile;
				updateRenderSettings();
				overlay.groups = storage.loadGroups();
				rules = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
				rules.putAll(storage.load());
				restoreTagOrder();
				rebuildMatches();
				refreshPanel();
			});
		}
	}

	private void updateRenderSettings()
	{
		Map<HighlightColor, Color> colors = new EnumMap<>(HighlightColor.class);
		for (HighlightColor channel : HighlightColor.values())
		{
			colors.put(channel, channel.defaultColor.apply(settings));
		}
		overlay.defaultColors = Collections.unmodifiableMap(colors);
		overlay.borderWidths = new BorderWidths(settings);
	}

	private NameOutlines.Rule newTag(String name)
	{
		return new NameOutlines.Rule(name, settings.defaultStyles().styles);
	}

	private void restoreTagOrder()
	{
		tagOrder.clear();
		for (String key : storage.loadTagOrder())
		{
			NameOutlines.Rule rule = key == null ? null : rules.get(key);
			if (rule != null) tagOrder.add(rule.name);
		}
		// Legacy and newly imported tags follow the last explicitly ordered entry.
		tagOrder.addAll(rules.keySet());
	}

	private void appendTag(NameOutlines.Rule rule)
	{
		tagOrder.remove(rule.name);
		tagOrder.add(rule.name);
		storage.saveTagOrder(List.copyOf(tagOrder));
	}

	private void refreshPanel()
	{
		HighlightsPanel target = panel;
		long profile = loadedProfile;
		Map<HighlightColor, Color> defaults = overlay.defaultColors;
		BorderWidths borderWidths = overlay.borderWidths;
		Map<String, TagGroup> groups = overlay.groups;
		List<HighlightsPanel.Row> rows = new ArrayList<>();
		for (String key : tagOrder)
		{
			NameOutlines.Rule rule = rules.get(key);
			if (rule != null) rows.add(new HighlightsPanel.Row(rule));
		}
		Runnable update = () ->
		{
			if (target != null && panel == target)
			{
				target.showRules(profile, rows, defaults, groups, borderWidths);
			}
		};
		// Group, tag and order notifications can arrive together. Only paint the latest snapshot.
		if (pendingPanelUpdate.getAndSet(update) == null)
		{
			SwingUtilities.invokeLater(() ->
			{
				Runnable latest = pendingPanelUpdate.getAndSet(null);
				if (latest != null) latest.run();
			});
		}
	}

	private void rebuildMatches()
	{
		overlay.matches.clear();
		List<NPC> actors = new ArrayList<>();
		if (!rules.isEmpty()) collectActors(client.getTopLevelWorldView(), actors);
		spawns.seed(rules, actors);
		actors.forEach(this::match);
		spawns.resolve(client.getTickCount(), this::match);
	}

	private void collectActors(WorldView view, List<NPC> actors)
	{
		if (view != null)
		{
			for (NPC npc : view.npcs())
			{
				actors.add(npc);
			}
			for (WorldView child : view.worldViews())
			{
				collectActors(child, actors);
			}
		}
	}

	private NameOutlines.Rule familyOrDefinition(NPC npc)
	{
		NameOutlines.Rule exact = rules.get(NameOutlines.definition(npc.getId()));
		if (exact != null) return exact;
		return matchingFamily(npc);
	}

	private NameOutlines.Rule matchingFamily(NPC npc)
	{
		NameOutlines.Rule family = rules.get(NameOutlines.family(npc));
		if (family != null && family.includedIds() != null && !family.includesId(NameOutlines.formId(npc))) return null;
		return family;
	}

	private void match(NPC npc)
	{
		String key = spawns.key(npc);
		NameOutlines.Rule rule = key == null ? familyOrDefinition(npc) : rules.get(key);
		if (rule == null)
		{
			overlay.matches.remove(npc);
		}
		else
		{
			overlay.matches.put(npc, rule);
		}
	}

	private void queueMatch(NPC npc)
	{
		match(npc);
		if (!rules.isEmpty())
		{
			recheckAfterUpdate.add(npc);
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		queueMatch(event.getNpc());
	}

	@Subscribe
	public void onNpcChanged(NpcChanged event)
	{
		NPC npc = event.getNpc();
		queueMatch(npc);
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		NPC npc = event.getNpc();
		overlay.matches.remove(npc);
		recheckAfterUpdate.remove(npc);
		spawns.despawn(npc);
	}

	@Subscribe
	public void onWorldViewUnloaded(WorldViewUnloaded event)
	{
		overlay.matches.keySet().removeIf(npc -> npc.getWorldView() == event.getWorldView());
		recheckAfterUpdate.removeIf(npc -> npc.getWorldView() == event.getWorldView());
		spawns.unload(event.getWorldView());
		sceneChanged = true;
	}

	@Subscribe
	public void onWorldViewLoaded(WorldViewLoaded event)
	{
		sceneChanged = true;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOADING || state == GameState.LOGGED_IN)
		{
			sceneChanged = true;
		}
		if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
		{
			overlay.matches.clear();
			recheckAfterUpdate.clear();
			lastPlayerLocation = null;
			sceneChanged = false;
			spawns.clear();
			spawns.seed(rules, List.of());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		WorldPoint location = client.getLocalPlayer() == null ? null : client.getLocalPlayer().getWorldLocation();
		boolean relocated = sceneChanged || (location != null && lastPlayerLocation != null
			&& lastPlayerLocation.distanceTo(location) > 2);
		lastPlayerLocation = location;
		sceneChanged = false;
		if (relocated)
		{
			spawns.forgetRespawnSlots();
			rebuildMatches();
		}
		else
		{
			for (NPC npc : recheckAfterUpdate)
			{
				match(npc);
				spawns.watch(npc);
			}
			spawns.resolve(client.getTickCount(), this::match);
		}
		recheckAfterUpdate.clear();
	}

	// Let default-priority handlers finish formatting Examine before copying its target.
	@Subscribe(priority = -1)
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		MenuEntry examine = event.getMenuEntry();
		if (examine.getType() != MenuAction.EXAMINE_NPC || !client.isKeyPressed(KeyCode.KC_SHIFT)) return;
		NPC actor = examine.getNpc();
		if (actor == null) return;
		long profile = loadedProfile;
		NameOutlineMenu menu = new NameOutlineMenu(client.getMenu(), examine, actor,
			npc -> isCurrentProfile(profile) && isCurrentActor(npc));
		if (!menu.name.isEmpty()) addTagActions(profile, menu);
	}

	private boolean isCurrentActor(NPC npc)
	{
		WorldView view = npc.getWorldView();
		return view != null && view == client.getWorldView(view.getId()) && view.npcs().byIndex(npc.getIndex()) == npc;
	}

	private void addTagActions(long profile, NameOutlineMenu menu)
	{
		String key = NameOutlines.definition(menu.id);
		boolean named = !menu.name.startsWith("\0");
		NameOutlines.Rule exact = rules.get(key);
		NameOutlines.Rule family = rules.get(menu.name);
		Set<Integer> ids = family == null ? null : family.includedIds();

		// Older tags for unnamed NPCs were saved under their displayed form.
		NameOutlines.Rule idTag = exact == null && !named ? family : exact;
		if (idTag != null)
		{
			menu.add("Un-tag (ANI)", () -> removeMenuTag(profile, idTag));
		}
		else if (ids != null && menu.form >= 0)
		{
			boolean included = ids.contains(menu.form);
			menu.add(included ? "Un-tag (ANI)" : "Tag (ANI)", () ->
			{
				Set<Integer> selected = new HashSet<>(ids);
				if (included) selected.remove(menu.form);
				else selected.add(menu.form);
				setHighlightIds(panel, profile, family.name, ids, selected);
			});
		}
		else if (menu.id >= 0)
		{
			menu.add("Tag (ANI)", () -> addMenuTag(key, menu));
		}

		if (named)
		{
			if (family == null)
			{
				menu.add("Tag-all (ANI)", () -> addMenuTag(menu.name, menu));
			}
			else if (ids != null)
			{
				menu.add("Tag-all (ANI)", () -> setHighlightIds(panel, profile, family.name, ids, null));
			}
			else
			{
				menu.add("Un-tag-all (ANI)", () -> removeMenuTag(profile, family));
			}
		}

		if (spawns.key(menu.actor) != null || exact != null || (family != null && family.includesId(menu.form)))
		{
			menu.add("Edit tag (ANI)", () -> editFromMenu(profile, menu.actor));
		}
	}

	private void removeMenuTag(long profile, NameOutlines.Rule tag)
	{
		// Never delete a replacement tag or a selection narrowed while the menu was open.
		if (rules.get(tag.name) == tag && tag.includedIds() == null) remove(profile, tag.name);
	}

	private void addMenuTag(String key, NameOutlineMenu menu)
	{
		if (rules.containsKey(key)) return;
		NameOutlines.Rule rule = newTag(key);
		if (NameOutlines.isDefinition(key)) rule.npcName = NameOutlines.cleanName(menu.actor.getName());
		else if (menu.form >= 0) rule.previewId = menu.form;
		rules.put(key, rule);
		appendTag(rule);
		storage.save(rule);
		requestReload();
	}

	private void editFromMenu(long profile, NPC npc)
	{
		List<String> matches = new ArrayList<>(3);
		String individual = spawns.key(npc);
		if (individual != null) matches.add(individual);
		NameOutlines.Rule exact = rules.get(NameOutlines.definition(npc.getId()));
		if (exact != null) matches.add(exact.name);
		NameOutlines.Rule family = matchingFamily(npc);
		if (family != null) matches.add(family.name);
		if (!matches.isEmpty())
		{
			WeakReference<NPC> actor = new WeakReference<>(npc);
			openEditor(profile, matches, individual != null ? null : () -> tagSpawn(profile, actor));
		}
	}

	private void tagSpawn(long profile, WeakReference<NPC> actor)
	{
		clientThread.invoke(() ->
		{
			if (!isCurrentProfile(profile)) return;
			NPC npc = actor.get();
			NameOutlines.Rule spawn = npc == null ? null : selectOne(profile, npc);
			if (spawn != null) openEditor(profile, List.of(spawn.name), null);
			else
			{
				HighlightsPanel source = panel;
				SwingUtilities.invokeLater(() -> source.showFeedback(profile, "That NPC is no longer here. Shift-right-click it again."));
			}
		});
	}

	private void openEditor(long profile, List<String> matches, Runnable tagSpawn)
	{
		HighlightsPanel source = panel;
		SwingUtilities.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(profile)) return;
			if (!sidebarIconVisible)
			{
				sidebarIconVisible = true;
				toolbar.addNavigation(navigation);
			}
			// ClientToolbar queues registration on the EDT. Open after that registration.
			SwingUtilities.invokeLater(() ->
			{
				if (source != panel || !isCurrentProfile(profile) || !sidebarIconVisible) return;
				toolbar.openPanel(navigation);
				source.editMatches(profile, matches, tagSpawn);
			});
		});
	}

	NameOutlines.Rule selectOne(long profile, NPC npc)
	{
		if (!isCurrentProfile(profile) || !isCurrentActor(npc))
		{
			return null;
		}
		String current = spawns.key(npc);
		if (current != null)
		{
			return rules.get(current);
		}
		WorldPoint anchor = IndividualTag.location(npc);
		if (anchor == null)
		{
			return null;
		}
		String key = new IndividualTag(IndividualTag.baseId(npc), npc.getIndex(), npc.getWorldView().isInstance(), anchor).key();
		NameOutlines.Rule parent = familyOrDefinition(npc);
		NameOutlines.Rule rule = rules.get(key);
		if (rule == null)
		{
			rule = parent == null ? newTag(key) : parent.copyAs(key);
			rule.npcName = NameOutlines.cleanName(npc.getName());
			rules.put(key, rule);
			appendTag(rule);
		}
		spawns.bind(npc, rule);
		match(npc);
		storage.save(rule);
		refreshPanel();
		return rule;
	}

	void requestNpcNames(HighlightsPanel source, long profile)
	{
		clientThread.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(profile)) return true;
			openDirectory();
			if (directory != null && !directory.buildNextBatch(client)) return false;
			List<String> names = directory == null ? List.of() : List.copyOf(directory.names());
			SwingUtilities.invokeLater(() ->
			{
				if (source == panel) source.showNpcNames(profile, names);
			});
			return true;
		});
	}

	void addFromSidebar(HighlightsPanel source, long profile, String query)
	{
		clientThread.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(profile))
			{
				return true;
			}
			openDirectory();
			String message = "NPC definitions are loading. Try again shortly.";
			boolean suggest = false;
			if (directory != null)
			{
				if (!directory.buildNextBatch(client))
				{
					return false; // Continue on the next client cycle.
				}
				NpcDirectory.Result found = directory.lookup(client, query);
				if (found == null)
				{
					suggest = query.strip().length() >= 2 && !query.strip().chars().allMatch(Character::isDigit);
					message = suggest ? "No exact match. Choose a suggestion or edit the name." : "No NPC found. Check the name or ID.";
				}
				else
				{
					boolean exists = rules.containsKey(found.name);
					if (!exists)
					{
						NameOutlines.Rule rule = newTag(found.name);
						if (NameOutlines.isDefinition(found.name))
						{
							rule.npcName = directory.displayName(client, found.ids.get(0));
						}
						rules.put(rule.name, rule);
						appendTag(rule);
						storage.save(rule);
					}
					String ids = found.ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
					message = (exists ? "Already saved " : "Added ") + (NameOutlines.isDefinition(found.name)
						? directory.displayName(client, found.ids.get(0)) + " · ID " + ids : found.name + "\nIDs: " + ids);
				}
			}
			String result = message;
			boolean reopen = suggest;
			SwingUtilities.invokeLater(() ->
			{
				if (source == panel)
				{
					source.finishLookup(profile, result, reopen);
				}
			});
			return true;
		});
	}

	private boolean isCurrentProfile(long profile)
	{
		return panel != null && loadedProfile == profile && config.getProfile().getId() == profile;
	}

	void resolveFilterNames(HighlightsPanel source, long profile, Set<Integer> ids, Consumer<Map<Integer, Set<String>>> result)
	{
		Iterator<Integer> remaining = ids.iterator();
		Map<Integer, Set<String>> names = new HashMap<>();
		clientThread.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(profile)) return true;
			openDirectory();
			for (int count = 0; count < NpcDirectory.BATCH_SIZE && remaining.hasNext(); count++)
			{
				int id = remaining.next();
				String name = directory == null ? "" : directory.displayName(client, id);
				Set<String> aliases = new HashSet<>();
				if (!name.isEmpty()) aliases.add(name);
				names.put(id, aliases);
			}
			if (remaining.hasNext()) return false;
			for (NPC npc : overlay.matches.keySet())
			{
				String name = NameOutlines.cleanName(npc.getName());
				if (name.isEmpty()) continue;
				for (int id : new int[]{npc.getId(), IndividualTag.baseId(npc), NameOutlines.formId(npc)})
				{
					Set<String> aliases = names.get(id);
					if (aliases != null) aliases.add(name);
				}
			}
			SwingUtilities.invokeLater(() ->
			{
				if (source == panel) result.accept(names);
			});
			return true;
		});
	}

	private void openDirectory()
	{
		if (directory == null && client.getGameState().getState() >= GameState.LOGIN_SCREEN.getState())
		{
			directory = NpcDirectory.open(client);
		}
	}

	void requestModel(HighlightsPanel source, long profile, String key, NpcModelPreview preview)
	{
		PreviewRequest request = new PreviewRequest(source, profile, key, preview);
		clientThread.invokeLater(() ->
		{
			if (!request.current()) return;
			previewRequests.removeIf(older -> older.preview == preview);
			previewRequests.addLast(request);
		});
	}

	// Spend at most one directory batch or one model attempt per client tick across all editors.
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		if (pendingImport != null)
		{
			pendingImport.advance();
			return;
		}
		if (previewRequests.isEmpty()) return;
		long now = System.nanoTime();
		for (int remaining = previewRequests.size(); remaining > 0; remaining--)
		{
			PreviewRequest request = previewRequests.removeFirst();
			if (!request.current()) continue;
			if (request.nextAttempt != 0 && now - request.nextAttempt < 0)
			{
				previewRequests.addLast(request);
				continue;
			}
			if (!isCurrentProfile(request.profile)) continue;
			NameOutlines.Rule rule = rules.get(request.key);
			if (rule == null) continue;
			if (!request.load(rule, now)) previewRequests.addLast(request);
			break;
		}
	}

	private final class PreviewRequest
	{
		private final HighlightsPanel source;
		private final long profile;
		private final String key;
		private final NpcModelPreview preview;
		private final int generation;
		private int attempts;
		private long nextAttempt;
		private Integer variantId;

		private PreviewRequest(HighlightsPanel source, long profile, String key, NpcModelPreview preview)
		{
			this.source = source;
			this.profile = profile;
			this.key = key;
			this.preview = preview;
			generation = preview.generation();
		}

		private boolean current()
		{
			return source == panel && preview.active() && preview.generation() == generation;
		}

		private void deliver(Runnable result)
		{
			SwingUtilities.invokeLater(() ->
			{
				if (current()) result.run();
			});
		}

		private boolean load(NameOutlines.Rule rule, long now)
		{
			if (rule.byName() && variantId == null)
			{
				openDirectory();
				if (directory != null && !directory.isBuilt())
				{
					directory.buildNextBatch(client);
					return false;
				}
				List<PreviewVariant> variants = nameVariants(rule, overlay.matches.keySet(), true);
				if (!variants.isEmpty())
				{
					PreviewVariant automatic = variants.stream().filter(v -> rule.includesId(v.id)).findFirst().orElse(variants.get(0));
					variantId = variants.stream().filter(v -> v.id.equals(rule.previewId))
						.findFirst().orElse(automatic).id;
					deliver(() -> preview.showVariants(variants));
				}
			}
			NPC actor = overlay.matches.keySet().stream().filter(npc -> matchesPreview(rule, npc))
				.filter(npc -> variantId == null || (npc.getTransformedComposition() != null
					&& npc.getTransformedComposition().getId() == variantId))
				.min(Comparator.comparingInt(NPC::getId).thenComparingInt(NPC::getIndex)).orElse(null);
			NPCComposition form = actor == null ? null : actor.getTransformedComposition();
			if (form == null)
			{
				actor = null;
				if (variantId != null)
				{
					form = client.getNpcDefinition(variantId);
				}
				else if (!rule.byName())
				{
					// Numeric lookups only need the sorted ID list, not the name index.
					openDirectory();
					if (directory != null) form = previewDefinition(rule);
				}
			}
			boolean lastAttempt = ++attempts >= 24;
			NpcPreviewMesh mesh = form == null ? null : NpcPreviewMesh.load(client, form, actor, lastAttempt);
			if (mesh == null && !lastAttempt)
			{
				nextAttempt = now + TimeUnit.MILLISECONDS.toNanos(250);
				return false;
			}
			deliver(() -> preview.showMesh(mesh));
			return true;
		}
	}

	private List<PreviewVariant> nameVariants(NameOutlines.Rule rule, Iterable<NPC> nearbyActors, boolean modelsOnly)
	{
		Map<Integer, PreviewVariant> variants = new TreeMap<>();
		NpcDirectory.Result family = directory == null ? null : directory.lookup(client, rule.name);
		if (family != null)
		{
			for (int id : family.ids)
			{
				NPCComposition form = resolvedDefinition(id);
				if (form != null && rule.name.equalsIgnoreCase(NameOutlines.cleanName(form.getName()))
					&& (!modelsOnly || hasModel(form)))
				{
					variants.put(form.getId(), PreviewVariant.of(form, false));
				}
			}
		}
		for (NPC actor : nearbyActors)
		{
			if (matchesPreview(rule, actor))
			{
				NPCComposition form = actor.getTransformedComposition();
				if (form != null)
				{
					variants.put(form.getId(), PreviewVariant.of(form, true));
				}
				else if (!modelsOnly && actor.getId() >= 0)
				{
					variants.putIfAbsent(actor.getId(), PreviewVariant.idOnly(actor.getId()));
				}
			}
		}
		return variants.values().stream().sorted(PreviewVariant.PREFERENCE).collect(Collectors.toList());
	}

	void chooseHighlightIds(HighlightsPanel source, HighlightsPanel.IdRequest request)
	{
		clientThread.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(request.profile) || !source.isChoosingIds(request)) return true;
			NameOutlines.Rule rule = rules.get(request.name);
			if (rule == null || !rule.byName()) return true;
			openDirectory();
			if (directory != null && !directory.buildNextBatch(client)) return false;
			// Include runtime names, even for actors excluded by the current selection.
			List<NPC> actors = new ArrayList<>();
			collectActors(client.getTopLevelWorldView(), actors);
			List<PreviewVariant> choices = nameVariants(rule, actors, false);
			SwingUtilities.invokeLater(() ->
			{
				if (source == panel) source.reviewHighlightIds(request, choices);
			});
			return true;
		});
	}

	void setHighlightIds(HighlightsPanel source, long profile, String name, Set<Integer> original, Set<Integer> selected)
	{
		clientThread.invoke(() ->
		{
			if (source != panel || !isCurrentProfile(profile)) return;
			NameOutlines.Rule rule = rules.get(name);
			if (rule == null || !rule.byName()) return;
			if (!Objects.equals(original, rule.includedIds()))
			{
				SwingUtilities.invokeLater(() -> source.showFeedback(profile, "This ID selection changed. Reopen Highlight IDs to edit it."));
				return;
			}
			if (!Objects.equals(original, selected))
			{
				rule.setIncludedIds(selected);
				storage.save(rule);
				requestReload();
			}
		});
	}

	void setPreviewVariant(long profile, String name, Integer id)
	{
		editRule(profile, name, rule -> rule.previewId = id, true);
	}

	private boolean matchesPreview(NameOutlines.Rule rule, NPC npc)
	{
		if (rule.individual != null) return rule.name.equals(spawns.key(npc));
		if (NameOutlines.isDefinition(rule.name)) return rule.name.equals(NameOutlines.definition(npc.getId()));
		return rule.name.equalsIgnoreCase(NameOutlines.family(npc));
	}

	private NPCComposition previewDefinition(NameOutlines.Rule rule)
	{
		String query = rule.individual == null ? rule.name.substring(1) : Integer.toString(rule.individual.definition);
		NpcDirectory.Result found = directory.lookup(client, query);
		NPCComposition form = found == null ? null : resolvedDefinition(found.ids.get(0));
		return form != null && hasModel(form) ? form : null;
	}

	private NPCComposition resolvedDefinition(int id)
	{
		NPCComposition form = client.getNpcDefinition(id);
		return form != null && form.getConfigs() != null ? form.transform() : form;
	}

	private static boolean hasModel(NPCComposition form)
	{
		return form.getModels() != null && form.getModels().length > 0;
	}

	void importFromPlugin(HighlightsPanel source, long profile, PluginHighlights.Source plugin)
	{
		clientThread.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(profile))
			{
				return true;
			}
			openDirectory();
			if (directory == null)
			{
				SwingUtilities.invokeLater(() -> source.showFeedback(profile, "NPC definitions are loading. Try the import again shortly."));
				return true;
			}
			if (!directory.buildNextBatch(client))
			{
				return false;
			}
			previewImport(source, profile, new PluginHighlights(plugin, config, directory, client).prepare());
			return true;
		});
	}

	void previewImport(HighlightsPanel source, long profile, Supplier<HighlightShare.Bundle> incoming)
	{
		clientThread.invokeLater(() ->
		{
			if (source != panel || !isCurrentProfile(profile)) return true;
			if (reloadQueued.get() || pendingImport != null) return false;
			long revision = configRevision.get();
			Map<String, NameOutlines.Rule> local = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
			rules.forEach((key, rule) -> local.put(key, rule.copyAs(rule.name)));
			Map<String, TagGroup> groups = overlay.groups;
			Map<HighlightColor, Color> defaults = overlay.defaultColors;
			SwingUtilities.invokeLater(() ->
			{
				if (source == panel)
				{
					source.prepareImport(profile, revision, () -> new HighlightImport(incoming.get(), local, groups, defaults));
				}
			});
			return true;
		});
	}

	void applyImport(HighlightsPanel source, long profile, long revision, HighlightImport.Selection selection)
	{
		clientThread.invoke(() ->
		{
			if (source != panel || !isCurrentProfile(profile) || selection.isEmpty()) return;
			if (pendingImport != null || revision != configRevision.get())
			{
				SwingUtilities.invokeLater(() -> source.showFeedback(profile,
					"Highlights changed while the preview was open. Preview the import again."));
				return;
			}
			pendingImport = new ImportJob(source, profile, configRevision.incrementAndGet(), selection);
			if (selection.entries.size() <= HighlightImport.BATCH_SIZE) pendingImport.advance();
			else pendingImport.progress();
		});
	}

	private final class ImportJob
	{
		private final HighlightsPanel source;
		private final long profile;
		private final long revision;
		private final HighlightImport.Selection selection;
		private int written;

		private ImportJob(HighlightsPanel source, long profile, long revision, HighlightImport.Selection selection)
		{
			this.source = source;
			this.profile = profile;
			this.revision = revision;
			this.selection = selection;
		}

		private void advance()
		{
			if (source != panel || !isCurrentProfile(profile))
			{
				pendingImport = null;
				return;
			}
			if (revision != configRevision.get())
			{
				stop("Highlights changed");
				return;
			}
			writingImport = true;
			try
			{
				int start = written;
				written = selection.applyBatch(storage, tagOrder, start);
				if (start == 0 && selection.addedGroups > 0) overlay.groups = selection.groups;
				for (int i = start; i < written; i++)
				{
					NameOutlines.Rule incoming = selection.entries.get(i).incoming;
					rules.put(incoming.name, incoming);
				}
			}
			catch (RuntimeException ex)
			{
				stop("Could not save all highlights");
				throw ex;
			}
			finally
			{
				writingImport = false;
			}
			if (written == selection.entries.size())
			{
				pendingImport = null;
				rebuildMatches();
				refreshPanel();
				finish("Imported " + written + (written == 1 ? " tag" : " tags") + " and "
					+ selection.addedGroups + (selection.addedGroups == 1 ? " new group." : " new groups."));
			}
			else if (written % (HighlightImport.BATCH_SIZE * 8) == 0) progress();
		}

		private void progress()
		{
			String message = "Importing " + written + " of " + selection.entries.size() + " tags…";
			SwingUtilities.invokeLater(() -> source.importStatus(profile, true, message));
		}

		private void stop(String reason)
		{
			pendingImport = null;
			requestReload();
			finish(reason + ". Preview again to import remaining tags.");
		}

		private void finish(String message)
		{
			SwingUtilities.invokeLater(() -> source.importStatus(profile, false, message));
		}
	}

	void nameGroup(long profile, String id, String input)
	{
		clientThread.invoke(() ->
		{
			if (!isCurrentProfile(profile) || TagGroup.UNGROUPED.id.equals(id))
			{
				return;
			}
			String name = TagGroup.normalizeName(input);
			Map<String, TagGroup> groups = new LinkedHashMap<>(overlay.groups);
			TagGroup existing = groups.get(id);
			if (id != null && existing == null)
			{
				return;
			}
			boolean valid = TagGroup.validName(name);
			if (!valid || groups.values().stream().anyMatch(group -> !group.id.equals(id) && group.name.equalsIgnoreCase(name)))
			{
				HighlightsPanel target = panel;
				SwingUtilities.invokeLater(() ->
				{
					if (target == panel && target != null)
					{
						target.showFeedback(profile, valid ? "That group name is already in use."
							: name.isEmpty() ? "Enter a group name." : "Remove control characters from the group name.");
					}
				});
				return;
			}
			String key = existing == null ? UUID.randomUUID().toString() : existing.id;
			groups.put(key, new TagGroup(key, name, existing == null || existing.visible));
			saveGroups(groups);
		});
	}

	void setGroupVisible(long profile, String id, boolean visible)
	{
		clientThread.invoke(() ->
		{
			TagGroup group = overlay.groups.get(id);
			if (isCurrentProfile(profile) && group != null && group.visible != visible)
			{
				Map<String, TagGroup> groups = new LinkedHashMap<>(overlay.groups);
				groups.put(id, new TagGroup(id, group.name, visible));
				saveGroups(groups);
			}
		});
	}

	void removeGroup(long profile, String id)
	{
		clientThread.invoke(() ->
		{
			if (isCurrentProfile(profile) && !TagGroup.UNGROUPED.id.equals(id) && overlay.groups.containsKey(id))
			{
				Map<String, TagGroup> groups = new LinkedHashMap<>(overlay.groups);
				groups.remove(id);
				// Membership resolves to Ungrouped as soon as this ID disappears.
				saveGroups(groups);
			}
		});
	}

	void deleteGroup(long profile, TagGroup group, Set<String> confirmed)
	{
		clientThread.invoke(() ->
		{
			if (!isCurrentProfile(profile) || TagGroup.UNGROUPED.id.equals(group.id)) return;
			TagGroup current = overlay.groups.get(group.id);
			Set<String> members = rules.values().stream().filter(rule -> group.id.equals(rule.groupId))
				.map(rule -> rule.name).collect(Collectors.toSet());
			if (current == null || !current.name.equals(group.name) || !members.equals(confirmed))
			{
				HighlightsPanel target = panel;
				SwingUtilities.invokeLater(() -> target.showFeedback(profile, "Group changed. Review its tags and try again."));
				return;
			}
			removeTags(members);
			Map<String, TagGroup> groups = new LinkedHashMap<>(overlay.groups);
			groups.remove(group.id);
			saveGroups(groups);
		});
	}

	void reorderGroups(long profile, List<String> order)
	{
		clientThread.invoke(() ->
		{
			if (!isCurrentProfile(profile)) return;
			List<String> reordered = reorderVisible(overlay.groups.keySet(), order);
			if (reordered.isEmpty()) return;
			Map<String, TagGroup> groups = new LinkedHashMap<>();
			for (String id : reordered) groups.put(id, overlay.groups.get(id));
			saveGroups(groups);
		});
	}

	void reorderTags(long profile, String groupId, List<String> order)
	{
		clientThread.invoke(() ->
		{
			if (!isCurrentProfile(profile) || !overlay.groups.containsKey(groupId)) return;
			for (String key : order)
			{
				NameOutlines.Rule rule = rules.get(key);
				if (rule == null || !groupId.equals(TagGroup.forRule(overlay.groups, rule).id)) return;
			}
			List<String> reordered = reorderVisible(tagOrder, order);
			if (reordered.isEmpty()) return;
			tagOrder.clear();
			tagOrder.addAll(reordered);
			storage.saveTagOrder(List.copyOf(tagOrder));
			refreshPanel();
		});
	}

	// A filtered drag only permutes visible slots. Other groups and hidden search results keep their positions.
	private static List<String> reorderVisible(Set<String> keys, List<String> order)
	{
		Set<String> visible = new HashSet<>(order);
		if (visible.size() != order.size() || !keys.containsAll(visible)) return List.of();
		Iterator<String> next = order.iterator();
		List<String> reordered = new ArrayList<>(keys.size());
		for (String key : keys) reordered.add(visible.contains(key) ? next.next() : key);
		return reordered;
	}

	private void saveGroups(Map<String, TagGroup> groups)
	{
		storage.saveGroups(groups);
		overlay.groups = groups;
		refreshPanel();
	}

	void moveToGroup(long profile, String name, String groupId)
	{
		editRule(profile, name, rule ->
		{
			if (overlay.groups.containsKey(groupId) && !groupId.equals(rule.groupId))
			{
				rule.groupId = groupId;
				appendTag(rule);
			}
		}, true);
	}

	void setVisible(long profile, String name, boolean visible)
	{
		editRule(profile, name, rule -> rule.visible = visible, true);
	}

	void pasteAppearance(long profile, String name, NameOutlines.Rule appearance)
	{
		editRule(profile, name, rule -> rule.applyAppearance(appearance), true);
	}

	void setStyleEnabled(long profile, String name, HighlightStyle style, boolean enabled)
	{
		editRule(profile, name, rule ->
		{
			if (enabled)
			{
				rule.enabled.add(style);
			}
			else
			{
				rule.enabled.remove(style);
			}
		}, true);
	}

	void changeColor(long profile, String name, HighlightColor channel, Color color, boolean save)
	{
		editRule(profile, name, rule -> rule.changeColor(channel, color, save), save);
	}

	private void editRule(long profile, String name, Consumer<NameOutlines.Rule> edit, boolean save)
	{
		clientThread.invoke(() ->
		{
			if (!isCurrentProfile(profile))
			{
				return;
			}
			NameOutlines.Rule rule = rules.get(name);
			if (rule != null)
			{
				edit.accept(rule);
				if (save)
				{
					savingAppearanceKey = NameOutlines.key(rule.name);
					try
					{
						storage.save(rule);
					}
					finally
					{
						savingAppearanceKey = null;
					}
					refreshPanel();
				}
			}
		});
	}

	void remove(long profile, String name)
	{
		clientThread.invoke(() ->
		{
			if (isCurrentProfile(profile) && rules.containsKey(name))
			{
				removeTags(Set.of(rules.get(name).name));
				refreshPanel();
			}
		});
	}

	private void removeTags(Set<String> names)
	{
		for (String name : names)
		{
			rules.remove(name);
			storage.remove(name);
		}
		tagOrder.removeAll(names);
		storage.saveTagOrder(List.copyOf(tagOrder));
		rebuildMatches();
	}
}
