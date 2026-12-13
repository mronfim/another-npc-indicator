package com.anothernpcindicator;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IndexDataBase;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.NpcChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;

import static com.anothernpcindicator.HighlightStyle.OUTLINE;
import static com.anothernpcindicator.HighlightStyle.TRUE_TILE;
import static com.anothernpcindicator.HighlightColor.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(MockitoJUnitRunner.class)
public class AnotherNpcIndicatorPluginTest
{
	@Mock private Client client;
	@Mock private ClientThread clientThread;
	@Mock(answer = Answers.RETURNS_DEEP_STUBS) private ConfigManager config;
	@Mock private NameOutlines storage;
	@Spy private AnotherNpcIndicatorConfig settings = new AnotherNpcIndicatorConfig() {};
	@Mock private ClientToolbar toolbar;
	@Mock private OverlayManager overlayManager;
	private final ModelOutlineRenderer renderer = mock(ModelOutlineRenderer.class);
	@Spy private NameOutlineOverlay overlay = new NameOutlineOverlay(mock(Client.class), renderer);
	@InjectMocks private AnotherNpcIndicatorPlugin plugin;
	private final NPC first = mock(NPC.class);
	private final NPC second = mock(NPC.class);

	@Before
	public void enable() throws Exception
	{
		when(config.getProfile().getId()).thenReturn(1L);
		doAnswer(call -> { call.getArgument(0, Runnable.class).run(); return null; })
			.when(clientThread).invokeLater(any(Runnable.class));
		doAnswer(call -> { call.getArgument(0, Runnable.class).run(); return null; })
			.when(clientThread).invoke(any(Runnable.class));
		when(first.getName()).thenReturn("Goblin");
		lenient().when(first.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, 0));
		when(second.getName()).thenReturn("GOBLIN");
		NPC guard = mock(NPC.class);
		when(guard.getName()).thenReturn("Goblin guard");
		WorldView view = mock(WorldView.class, RETURNS_DEEP_STUBS);
		var npcs = view.npcs();
		var children = view.worldViews();
		doAnswer(call -> List.of(first, second, guard).iterator()).when(npcs).iterator();
		doAnswer(call -> Collections.emptyIterator()).when(children).iterator();
		when(client.getTopLevelWorldView()).thenReturn(view);
		Map<String, NameOutlines.Rule> rules = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		rules.put("Goblin", new NameOutlines.Rule("Goblin", Color.BLUE));
		when(storage.load()).thenReturn(rules);
		when(storage.loadGroups()).thenReturn(Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED));
		SwingUtilities.invokeAndWait(plugin::startUp);
	}

	@After
	public void disable() throws Exception
	{
		SwingUtilities.invokeAndWait(plugin::shutDown);
	}

	@Test
	public void borderWidthsUpdateLiveForAllMatchesAndFollowTheActiveProfile()
	{
		assertEquals(2, overlay.borderWidths.outline);
		when(settings.outlineWidth()).thenReturn(7);
		when(settings.trueTileWidth()).thenReturn(4);
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(NameOutlines.GROUP);
		changed.setKey("outlineWidth");
		plugin.onConfigChanged(changed);
		overlay.render(null);
		verify(renderer).drawOutline(first, 7, Color.BLUE, 0);
		verify(renderer).drawOutline(second, 7, Color.BLUE, 0);
		assertEquals(4, overlay.borderWidths.stroke(TRUE_TILE).getLineWidth(), 0);
		assertEquals(2, overlay.borderWidths.stroke(HighlightStyle.TILE).getLineWidth(), 0);

		when(config.getProfile().getId()).thenReturn(2L);
		when(settings.outlineWidth()).thenReturn(1);
		when(settings.trueTileWidth()).thenReturn(2);
		plugin.onProfileChanged(new ProfileChanged());
		overlay.render(null);
		verify(renderer).drawOutline(first, 1, Color.BLUE, 0);
		verify(renderer).drawOutline(second, 1, Color.BLUE, 0);
		assertEquals(2, overlay.borderWidths.stroke(TRUE_TILE).getLineWidth(), 0);
		verify(storage, never()).save(any());
	}

	@Test
	public void previewSettingAppliesToOpenEditorsAndFollowsProfiles() throws Exception
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(NameOutlines.GROUP);
		changed.setKey(AnotherNpcIndicatorConfig.SHOW_NPC_PREVIEWS);
		when(settings.showNpcPreviews()).thenReturn(false);
		plugin.onConfigChanged(changed);
		SwingUtilities.invokeAndWait(() -> sidebar.editMatches(1, List.of("Goblin"), null));
		SwingUtilities.invokeAndWait(() -> HighlightsPanelTest.layoutPreviews(sidebar));
		plugin.onClientTick(null);
		verify(client, never()).getIndexConfig();
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(settings.showNpcPreviews()).thenReturn(true);
		plugin.onConfigChanged(changed);
		SwingUtilities.invokeAndWait(() -> HighlightsPanelTest.layoutPreviews(sidebar));
		plugin.onClientTick(null);
		verify(client).getIndexConfig();
		when(settings.showNpcPreviews()).thenReturn(false);
		when(config.getProfile().getId()).thenReturn(2L);
		plugin.onProfileChanged(new ProfileChanged());
		SwingUtilities.invokeAndWait(() -> sidebar.editMatches(2, List.of("Goblin"), null));
		SwingUtilities.invokeAndWait(() -> HighlightsPanelTest.layoutPreviews(sidebar));
		plugin.onClientTick(null);
		verify(client, times(1)).getIndexConfig();
		verify(storage, never()).save(any());
		assertEquals(2, overlay.matches.size());
	}

	@Test
	public void togglingTheSidebarOnlyChangesItsToolbarEntry() throws Exception
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		NavigationButton original = nav.getValue();
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(NameOutlines.GROUP);
		changed.setKey(AnotherNpcIndicatorConfig.SHOW_SIDEBAR_ICON);
		when(settings.showSidebarIcon()).thenReturn(false);
		plugin.onConfigChanged(changed);
		plugin.onConfigChanged(changed);
		SwingUtilities.invokeAndWait(() -> {});
		verify(toolbar).removeNavigation(original);

		NPC spawned = mock(NPC.class);
		when(spawned.getName()).thenReturn("Goblin");
		plugin.onNpcSpawned(new NpcSpawned(spawned));
		assertSame(overlay.matches.get(first), overlay.matches.get(spawned));
		assertTrue(overlay.matches.containsKey(spawned));
		verify(overlayManager, never()).remove(overlay);
		verify(storage, never()).save(any());

		when(settings.showSidebarIcon()).thenReturn(true);
		plugin.onConfigChanged(changed);
		SwingUtilities.invokeAndWait(() -> {});
		verify(toolbar, times(2)).addNavigation(original);
	}

	@Test
	public void hiddenSidebarStaysHiddenOnStartupAndFollowsTheActiveProfile() throws Exception
	{
		SwingUtilities.invokeAndWait(plugin::shutDown);
		clearInvocations(toolbar);
		when(settings.showSidebarIcon()).thenReturn(false);
		SwingUtilities.invokeAndWait(plugin::startUp);
		verifyNoInteractions(toolbar);
		assertNotNull(overlay.matches.get(first));

		when(config.getProfile().getId()).thenReturn(2L);
		when(settings.showSidebarIcon()).thenReturn(true);
		plugin.onProfileChanged(new ProfileChanged());
		SwingUtilities.invokeAndWait(() -> {});
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());

		when(config.getProfile().getId()).thenReturn(1L);
		when(settings.showSidebarIcon()).thenReturn(false);
		plugin.onProfileChanged(new ProfileChanged());
		SwingUtilities.invokeAndWait(() -> {});
		verify(toolbar).removeNavigation(nav.getValue());
	}

	@Test
	public void idSearchResolvesOffSceneFormsAndLiveDisplayNamesWithoutLoadingModels() throws Exception
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		when(index.getFileIds(9)).thenReturn(new int[]{NpcID.YAMA, NpcID.YAMA_THRONE_OCCUPIED});
		NPCComposition combat = mock(NPCComposition.class), throne = mock(NPCComposition.class);
		when(client.getNpcDefinition(NpcID.YAMA)).thenReturn(combat);
		when(combat.getName()).thenReturn("Yama");
		when(first.getTransformedComposition()).thenReturn(throne);
		when(throne.getId()).thenReturn(NpcID.YAMA_THRONE_OCCUPIED);
		AtomicReference<Map<Integer, Set<String>>> names = new AtomicReference<>();
		doAnswer(call -> call.getArgument(0, BooleanSupplier.class).getAsBoolean())
			.when(clientThread).invokeLater(any(BooleanSupplier.class));
		plugin.resolveFilterNames(sidebar, 1, Set.of(NpcID.YAMA, NpcID.YAMA_THRONE_OCCUPIED), names::set);
		SwingUtilities.invokeAndWait(() -> {});
		assertEquals(Set.of("Yama"), names.get().get(NpcID.YAMA));
		assertEquals(Set.of("Goblin"), names.get().get(NpcID.YAMA_THRONE_OCCUPIED));
		verify(client, never()).loadModelData(anyInt());
	}

	@Test
	public void yamaNameTagPrefersCombatOverTheNearbyThroneAndCanPinEitherForm() throws Exception
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		NameOutlines.Rule tag = new NameOutlines.Rule("Yama", Color.BLUE);
		when(storage.load()).thenReturn(Map.of(tag.name, tag));
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		when(index.getFileIds(9)).thenReturn(new int[]{NpcID.YAMA_THRONE_OCCUPIED, NpcID.YAMA});
		NPCComposition throne = mock(NPCComposition.class), boss = mock(NPCComposition.class);
		when(client.getNpcDefinition(NpcID.YAMA_THRONE_OCCUPIED)).thenReturn(throne);
		when(client.getNpcDefinition(NpcID.YAMA)).thenReturn(boss);
		when(throne.getName()).thenReturn("Yama");
		when(throne.getId()).thenReturn(NpcID.YAMA_THRONE_OCCUPIED);
		when(throne.getModels()).thenReturn(new int[]{77});
		when(boss.getName()).thenReturn("Yama");
		when(boss.getId()).thenReturn(NpcID.YAMA);
		when(boss.getModels()).thenReturn(new int[]{88});
		when(boss.getCombatLevel()).thenReturn(1238);
		when(first.getName()).thenReturn("Yama");
		when(first.getTransformedComposition()).thenReturn(throne);
		plugin.onProfileChanged(new ProfileChanged());
		NpcModelPreview preview = mock(NpcModelPreview.class);
		when(preview.active()).thenReturn(true);
		plugin.requestModel(sidebar, 1L, tag.name, preview);
		plugin.onClientTick(null);
		plugin.onClientTick(null);
		verify(client).loadModelData(88);
		verify(client, never()).loadModelData(77);
		SwingUtilities.invokeAndWait(() -> {});
		verify(preview).showVariants(argThat(list -> list.size() == 2 && list.get(0).id == NpcID.YAMA));

		plugin.setPreviewVariant(1L, tag.name, NpcID.YAMA_THRONE_OCCUPIED);
		verify(storage).save(tag);
		assertSame(tag, overlay.matches.get(first));
		plugin.requestModel(sidebar, 1L, tag.name, preview);
		plugin.onClientTick(null);
		verify(client).loadModelData(77);
		plugin.setPreviewVariant(1L, tag.name, null);
		plugin.requestModel(sidebar, 1L, tag.name, preview);
		plugin.onClientTick(null);
		verify(client, times(2)).loadModelData(88);

		plugin.setHighlightIds(sidebar, 1, tag.name, null, Set.of(NpcID.YAMA_THRONE_OCCUPIED));
		plugin.requestModel(sidebar, 1L, tag.name, preview);
		plugin.onClientTick(null);
		verify(client, times(2)).loadModelData(77);
		plugin.setPreviewVariant(1, tag.name, NpcID.YAMA);
		plugin.requestModel(sidebar, 1L, tag.name, preview);
		plugin.onClientTick(null);
		verify(client, times(3)).loadModelData(88);
		assertEquals(Set.of(NpcID.YAMA_THRONE_OCCUPIED), tag.includedIds());
	}

	@Test
	public void nameTagSelectionFiltersTheCurrentFormOnEditsSpawnsAndTransforms()
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		NameOutlines.Rule tag = new NameOutlines.Rule("Yama", Color.BLUE);
		when(storage.load()).thenReturn(Map.of(tag.name, tag));
		NPCComposition boss = mock(NPCComposition.class);
		when(boss.getId()).thenReturn(NpcID.YAMA);
		NPCComposition throne = mock(NPCComposition.class);
		when(throne.getId()).thenReturn(NpcID.YAMA_THRONE_OCCUPIED);
		when(first.getName()).thenReturn("Yama");
		when(second.getName()).thenReturn("Yama");
		when(first.getTransformedComposition()).thenReturn(boss);
		when(second.getTransformedComposition()).thenReturn(throne);
		tag.previewId = NpcID.YAMA_THRONE_OCCUPIED;
		plugin.onProfileChanged(new ProfileChanged());
		assertEquals(Set.of(first, second), overlay.matches.keySet());

		Set<Integer> combat = Set.of(NpcID.YAMA);
		plugin.setHighlightIds(sidebar, 1, tag.name, null, combat);
		assertEquals(Set.of(first), overlay.matches.keySet());
		assertEquals(Integer.valueOf(NpcID.YAMA_THRONE_OCCUPIED), tag.previewId);
		// An editor opened before the first save cannot overwrite it.
		plugin.setHighlightIds(sidebar, 1, tag.name, null, Set.of());
		assertEquals(combat, tag.includedIds());
		when(first.getTransformedComposition()).thenReturn(throne);
		plugin.onNpcChanged(new NpcChanged(first, null));
		assertTrue(overlay.matches.isEmpty());
		when(second.getTransformedComposition()).thenReturn(boss);
		plugin.onNpcDespawned(new NpcDespawned(second));
		plugin.onNpcSpawned(new NpcSpawned(second));
		assertEquals(Set.of(second), overlay.matches.keySet());
		plugin.setHighlightIds(sidebar, 1, tag.name, combat, Set.of());
		assertTrue(overlay.matches.isEmpty());
		plugin.setHighlightIds(sidebar, 1, tag.name, Set.of(), null);
		assertEquals(Set.of(first, second), overlay.matches.keySet());
		verify(storage, times(3)).save(tag);
	}

	@Test
	public void tenNamePreviewsShareOneDirectoryBatchPerClientTick()
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		int[] ids = new int[2 * NpcDirectory.BATCH_SIZE];
		for (int i = 0; i < ids.length; i++) ids[i] = i;
		when(index.getFileIds(NpcDirectory.NPC_CONFIG_GROUP)).thenReturn(ids);
		for (int i = 0; i < 10; i++)
		{
			NpcModelPreview preview = mock(NpcModelPreview.class);
			when(preview.active()).thenReturn(true);
			plugin.requestModel(sidebar, 1, "Goblin", preview);
		}
		verify(client, never()).getNpcDefinition(anyInt());
		plugin.onClientTick(null);
		verify(client, times(NpcDirectory.BATCH_SIZE)).getNpcDefinition(anyInt());
		plugin.onClientTick(null);
		verify(client, times(ids.length)).getNpcDefinition(anyInt());
		verify(client, never()).loadModelData(anyInt());
	}

	@Test
	public void previewQueueSkipsStaleRequestsAndGivesTheNextModelATurnWhileAssetsLoad()
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		int[] ids = {21, 42, 63};
		when(index.getFileIds(NpcDirectory.NPC_CONFIG_GROUP)).thenReturn(ids);
		Map<String, NameOutlines.Rule> tags = new LinkedHashMap<>();
		for (int id : ids)
		{
			String key = NameOutlines.definition(id);
			tags.put(key, new NameOutlines.Rule(key, Color.GREEN));
		}
		when(storage.load()).thenReturn(tags);
		plugin.onProfileChanged(new ProfileChanged());
		for (int id : ids)
		{
			NpcModelPreview preview = mock(NpcModelPreview.class);
			when(preview.active()).thenReturn(true);
			plugin.requestModel(sidebar, 1, NameOutlines.definition(id), preview);
			if (id == 21)
			{
				when(preview.generation()).thenReturn(1);
				continue;
			}
			NPCComposition form = mock(NPCComposition.class);
			when(client.getNpcDefinition(id)).thenReturn(form);
			when(form.getModels()).thenReturn(new int[]{id * 10});
		}
		plugin.onClientTick(null);
		verify(client, never()).getNpcDefinition(21);
		verify(client).loadModelData(420);
		verify(client, never()).loadModelData(630);
		plugin.onClientTick(null);
		verify(client).loadModelData(630);
		verify(client, times(2)).loadModelData(anyInt());
	}

	@Test
	public void scrollingAwayAndBackBeforeDeliveryDropsBothTheOldMeshAndItsChoices() throws Exception
	{
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(nav.capture());
		HighlightsPanel sidebar = (HighlightsPanel) nav.getValue().getPanel();
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		NPCComposition form = mock(NPCComposition.class);
		when(form.getId()).thenReturn(42);
		when(first.getTransformedComposition()).thenReturn(form);
		when(first.getAnimation()).thenReturn(-1);
		Model model = mock(Model.class);
		when(first.getModel()).thenReturn(model);
		when(model.getVerticesCount()).thenReturn(3);
		when(model.getVerticesX()).thenReturn(new float[]{0, 1, 2});
		when(model.getVerticesY()).thenReturn(new float[]{0, 1, 0});
		when(model.getVerticesZ()).thenReturn(new float[3]);
		when(model.getFaceCount()).thenReturn(1);
		when(model.getFaceIndices1()).thenReturn(new int[]{0});
		when(model.getFaceIndices2()).thenReturn(new int[]{1});
		when(model.getFaceIndices3()).thenReturn(new int[]{2});
		when(model.getFaceColors1()).thenReturn(new int[]{5000});
		when(model.getFaceColors3()).thenReturn(new int[]{-1});
		NpcModelPreview preview = mock(NpcModelPreview.class);
		when(preview.active()).thenReturn(true);
		SwingUtilities.invokeAndWait(() ->
		{
			// Queue both deliveries before Swing processes either one.
			plugin.requestModel(sidebar, 1, "Goblin", preview);
			plugin.onClientTick(null);
			when(preview.generation()).thenReturn(1);
			when(form.getId()).thenReturn(63);
			plugin.requestModel(sidebar, 1, "Goblin", preview);
			plugin.onClientTick(null);
		});
		SwingUtilities.invokeAndWait(() -> {});
		verify(first, times(2)).getModel();
		verify(preview).showMesh(any());
		verify(preview).showMesh(argThat(mesh -> mesh.definition == 63));
		verify(preview).showVariants(any());
		verify(preview).showVariants(argThat(list -> list.size() == 1 && list.get(0).id == 63));
	}

	@Test
	public void previewLoadsTheOffSceneGuardDefinitionAndStopsWhenItsEditorCloses()
	{
		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		HighlightsPanel sidebar = (HighlightsPanel) navigation.getValue().getPanel();
		String key = NameOutlines.definition(42);
		when(storage.load()).thenReturn(Map.of(key, new NameOutlines.Rule(key, Color.PINK)));
		plugin.onProfileChanged(new ProfileChanged());
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		when(index.getFileIds(9)).thenReturn(new int[]{21, 42});
		NPCComposition guard = mock(NPCComposition.class);
		when(guard.getModels()).thenReturn(new int[]{880});
		when(client.getNpcDefinition(42)).thenReturn(guard);
		NpcModelPreview preview = mock(NpcModelPreview.class);
		when(preview.active()).thenReturn(true);
		plugin.requestModel(sidebar, 1, key, preview);
		plugin.onClientTick(null);
		verify(client, never()).getNpcDefinition(21);
		verify(client).loadModelData(880);
		when(preview.active()).thenReturn(false);
		plugin.onClientTick(null);
		plugin.onClientTick(null);
		verify(preview, times(3)).active();
		verify(preview, never()).showMesh(any());
	}

	@Test
	public void importRequiresThePreviewedProfileAndRevision()
	{
		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		HighlightsPanel sidebar = (HighlightsPanel) navigation.getValue().getPanel();
		HighlightShare.Bundle bundle = new HighlightShare.Bundle();
		bundle.groups.put("Cave", new TagGroup("Cave", "Cave", false));
		NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.PINK);
		cow.groupId = "Cave";
		bundle.rules.put("Cow", cow);
		HighlightImport preview = new HighlightImport(bundle, Map.of(), storage.loadGroups(), overlay.defaultColors);
		HighlightImport.Selection selected = preview.select(Set.of("Cow"), false);
		plugin.applyImport(sidebar, 2L, 0L, selected);
		verify(storage, never()).save(any());
		ConfigChanged change = new ConfigChanged();
		change.setGroup(NameOutlines.GROUP);
		change.setKey("outlineBorder");
		plugin.onConfigChanged(change);
		plugin.applyImport(sidebar, 1L, 0L, selected);
		verify(storage, never()).saveGroups(any());
		verify(storage, never()).save(any());
		plugin.applyImport(sidebar, 1L, 1L, selected);
		verify(storage).saveGroups(preview.groups);
		verify(storage).save(preview.entries.get(0).incoming);
		verify(storage).saveTagOrder(List.of("Goblin", "Cow"));
	}

	@Test
	public void largeImportWritesOneBatchPerTickAndSavesOrderOnceAfterTheLastTag()
	{
		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		HighlightsPanel sidebar = (HighlightsPanel) navigation.getValue().getPanel();
		int size = 2 * HighlightImport.BATCH_SIZE + 3;
		HighlightImport.Selection selection = largeSelection(size);
		when(client.isClientThread()).thenReturn(true);
		doAnswer(call ->
		{
			NameOutlines.Rule rule = call.getArgument(0);
			ConfigChanged own = new ConfigChanged();
			own.setGroup(NameOutlines.GROUP);
			own.setKey(NameOutlines.key(rule.name));
			plugin.onConfigChanged(own);
			return null;
		}).when(storage).save(any());
		clearInvocations(storage);
		plugin.applyImport(sidebar, 1, 0, selection);
		verify(storage, never()).save(any());
		for (int step = 1; step <= 2; step++)
		{
			plugin.onClientTick(null);
			verify(storage, times(step * HighlightImport.BATCH_SIZE)).save(any());
			verify(storage, never()).saveTagOrder(any());
		}
		plugin.onClientTick(null);
		plugin.onClientTick(null);
		verify(storage, times(size)).save(any());
		verify(storage).saveGroups(selection.groups);
		List<String> expected = new ArrayList<>(List.of("Goblin"));
		selection.entries.forEach(entry -> expected.add(entry.incoming.name));
		verify(storage).saveTagOrder(expected);
		verify(storage, never()).load();
	}

	@Test
	public void changingProfilesDuringImportDoesNotWriteAnythingElseToTheNewProfile()
	{
		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		HighlightsPanel sidebar = (HighlightsPanel) navigation.getValue().getPanel();
		plugin.applyImport(sidebar, 1, 0, largeSelection(HighlightImport.BATCH_SIZE + 1));
		plugin.onClientTick(null);
		verify(storage, times(HighlightImport.BATCH_SIZE)).save(any());
		clearInvocations(storage);
		when(config.getProfile().getId()).thenReturn(2L);
		plugin.onProfileChanged(new ProfileChanged());
		plugin.onClientTick(null);
		plugin.onClientTick(null);
		verify(storage, never()).save(any());
		verify(storage, never()).saveGroups(any());
		verify(storage, never()).saveTagOrder(any());
	}

	@Test
	public void interveningEditsHaltAnImportBeforeReplacingAnyMoreTags()
	{
		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		HighlightsPanel sidebar = (HighlightsPanel) navigation.getValue().getPanel();
		plugin.applyImport(sidebar, 1, 0, largeSelection(HighlightImport.BATCH_SIZE + 1));
		plugin.onClientTick(null);
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(NameOutlines.GROUP);
		changed.setKey(NameOutlines.key("Guard 32"));
		plugin.onConfigChanged(changed);
		plugin.onClientTick(null);
		plugin.onClientTick(null);
		verify(storage, times(HighlightImport.BATCH_SIZE)).save(any());
	}

	private HighlightImport.Selection largeSelection(int count)
	{
		HighlightShare.Bundle bundle = new HighlightShare.Bundle();
		bundle.groups.put("Cave", new TagGroup("Cave", "Cave", true));
		for (int i = 0; i < count; i++)
		{
			NameOutlines.Rule guard = new NameOutlines.Rule("Guard " + i, Color.RED);
			guard.groupId = "Cave";
			bundle.rules.put(guard.name, guard);
		}
		return new HighlightImport(bundle, Map.of(), storage.loadGroups(), overlay.defaultColors)
			.select(bundle.rules.keySet(), false);
	}

	@Test
	public void pastedGroupNamesUseTheSameValidationOnCreateAndRename()
	{
		plugin.nameGroup(1, null, " God\tWars ");
		TagGroup group = List.copyOf(overlay.groups.values()).get(1);
		assertEquals("God Wars", group.name);
		plugin.nameGroup(1, null, "god wars");
		plugin.nameGroup(1, group.id, "Raid\u0007s");
		assertSame(group, overlay.groups.get(group.id));
		verify(storage).saveGroups(any());
		plugin.nameGroup(1, group.id, " Inferno\tWaves ");
		assertEquals("Inferno Waves", overlay.groups.get(group.id).name);
	}

	@Test
	public void filteredReorderKeepsHiddenSlotsAndAppendsNewGroupsAndTags()
	{
		TagGroup firstGroup = new TagGroup("first", "First", true);
		TagGroup lastGroup = new TagGroup("last", "Last", true);
		Map<String, TagGroup> groups = new LinkedHashMap<>();
		groups.put(firstGroup.id, firstGroup);
		groups.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		groups.put(lastGroup.id, lastGroup);
		when(storage.loadGroups()).thenReturn(groups);
		NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.BLUE);
		NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.GREEN);
		NameOutlines.Rule rat = new NameOutlines.Rule("Rat", Color.RED);
		NameOutlines.Rule goblin = new NameOutlines.Rule("Goblin", Color.ORANGE);
		goblin.groupId = firstGroup.id;
		when(storage.load()).thenReturn(Map.of(guard.name, guard, cow.name, cow, rat.name, rat, goblin.name, goblin));
		when(storage.loadTagOrder()).thenReturn(List.of("Ghost", "Guard", "Cow", "Goblin", "Rat", "Cow"));
		plugin.onProfileChanged(new ProfileChanged());
		plugin.reorderGroups(1, List.of("last", "first"));
		assertEquals(List.of("last", "ungrouped", "first"), List.copyOf(overlay.groups.keySet()));
		plugin.nameGroup(1, null, "New");
		assertEquals("New", List.copyOf(overlay.groups.values()).get(3).name);
		plugin.reorderTags(2, "ungrouped", List.of("Rat", "Guard"));
		plugin.reorderTags(1, "ungrouped", List.of("Goblin", "Guard"));
		plugin.reorderTags(1, "ungrouped", List.of("Guard", "Guard"));
		verify(storage, never()).saveTagOrder(any());
		plugin.reorderTags(1, "ungrouped", List.of("Rat", "Guard"));
		verify(storage).saveTagOrder(List.of("Rat", "Cow", "Goblin", "Guard"));
		plugin.moveToGroup(1, "Goblin", "ungrouped");
		verify(storage).saveTagOrder(List.of("Rat", "Cow", "Guard", "Goblin"));
	}

	@Test
	public void deletingAGroupRequiresAllConfirmedMembersAndKeepsUnrelatedRules()
	{
		TagGroup group = new TagGroup("raid", "Raid", false);
		NameOutlines.Rule goblin = new NameOutlines.Rule("Goblin", Color.RED);
		NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.PINK);
		NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.CYAN);
		goblin.groupId = guard.groupId = group.id;
		guard.visible = false;
		when(storage.load()).thenReturn(Map.of("Goblin", goblin, "Guard", guard, "Cow", cow));
		when(storage.loadGroups()).thenReturn(Map.of(group.id, group, TagGroup.UNGROUPED.id, TagGroup.UNGROUPED));
		plugin.onProfileChanged(new ProfileChanged());
		assertSame(goblin, overlay.matches.get(first));
		Set<String> confirmed = Set.of("Goblin", "Guard");
		plugin.deleteGroup(2, group, confirmed);
		plugin.deleteGroup(1, TagGroup.UNGROUPED, Set.of("Cow"));
		plugin.deleteGroup(1, group, Set.of("Goblin"));
		verify(storage, never()).remove(anyString());
		plugin.deleteGroup(1, group, confirmed);
		verify(storage).remove("Goblin");
		verify(storage).remove("Guard");
		verify(storage, never()).remove("Cow");
		verify(storage).saveTagOrder(List.of("Cow"));
		assertEquals(Set.of(TagGroup.UNGROUPED.id), overlay.groups.keySet());
		assertTrue(overlay.matches.isEmpty());
	}

	@Test
	public void groupEyePreservesTagVisibilityAndIndividualMembershipIsSaved()
	{
		plugin.nameGroup(1, null, "  Cave  ");
		TagGroup cave = overlay.groups.values().stream().filter(g -> g.name.equals("Cave")).findFirst().get();
		plugin.moveToGroup(1, "Goblin", cave.id);
		assertEquals(cave.id, overlay.matches.get(first).groupId);
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		when(client.getWorldView(view.getId())).thenReturn(view);
		when(first.getWorldView()).thenReturn(view);
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule tag = plugin.selectOne(1, first);
		assertEquals(cave.id, tag.groupId);
		plugin.setVisible(1, tag.name, false);

		plugin.setGroupVisible(1, cave.id, false);
		overlay.render(null);
		verifyNoInteractions(renderer);
		assertTrue(overlay.matches.get(second).visible);
		plugin.setGroupVisible(1, cave.id, true);
		overlay.render(null);
		verify(renderer).drawOutline(second, 2, Color.BLUE, 0);
		verify(renderer, never()).drawOutline(eq(first), anyInt(), any(), anyInt());

		clearInvocations(storage);
		plugin.moveToGroup(1, tag.name, TagGroup.UNGROUPED.id);
		verify(storage).save(tag);
		assertEquals(cave.id, overlay.matches.get(second).groupId);
		plugin.nameGroup(1, cave.id, "Dungeon");
		assertEquals("Dungeon", TagGroup.forRule(overlay.groups, overlay.matches.get(second)).name);
		plugin.removeGroup(2, cave.id); // Stale sidebar from a different profile
		assertTrue(overlay.groups.containsKey(cave.id));
		plugin.removeGroup(1, cave.id);
		assertEquals(TagGroup.UNGROUPED.id, TagGroup.forRule(overlay.groups, overlay.matches.get(second)).id);
		assertEquals(Color.BLUE, overlay.matches.get(second).overrides.get(OUTLINE_BORDER));
	}

	@Test
	public void outlinesExistingAndFutureMatchesAndRechecksTransforms()
	{
		assertEquals(2, overlay.matches.size());
		plugin.changeColor(1L, "Goblin", OUTLINE_BORDER, Color.RED, false);
		overlay.render(null);
		verify(renderer).drawOutline(first, 2, Color.RED, 0);
		verify(renderer).drawOutline(second, 2, Color.RED, 0);
		verify(storage, never()).save(any());
		plugin.changeColor(1L, "Goblin", OUTLINE_BORDER, Color.RED, true);
		verify(storage).save(argThat(rule -> rule.name.equals("Goblin") && Color.RED.equals(rule.overrides.get(OUTLINE_BORDER))));

		NPC spawned = mock(NPC.class);
		when(spawned.getName()).thenReturn("Goblin");
		plugin.onNpcSpawned(new NpcSpawned(spawned));
		assertEquals(Color.RED, overlay.matches.get(spawned).overrides.get(OUTLINE_BORDER));
		when(spawned.getName()).thenReturn("Goblin guard");
		plugin.onNpcChanged(new NpcChanged(spawned, null));
		assertFalse(overlay.matches.containsKey(spawned));
		plugin.onNpcDespawned(new NpcDespawned(first));
		assertEquals(Collections.singleton(second), overlay.matches.keySet());
	}

	@Test
	public void ordinaryContextMenuIsUntouched()
	{
		MenuEntry examine = mock(MenuEntry.class);
		when(examine.getType()).thenReturn(MenuAction.EXAMINE_NPC);
		plugin.onMenuEntryAdded(new MenuEntryAdded(examine));
		verify(examine, never()).getNpc();
		verify(client, never()).getMenu();
	}

	@Test
	public void shiftIgnoresOtherNpcActionsPluginEntriesAndMissingActors()
	{
		when(client.isKeyPressed(KeyCode.KC_SHIFT)).thenReturn(true);
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getType()).thenReturn(MenuAction.NPC_FIRST_OPTION, MenuAction.RUNELITE, MenuAction.EXAMINE_NPC);
		for (int i = 0; i < 3; i++) plugin.onMenuEntryAdded(new MenuEntryAdded(entry));
		verify(entry).getNpc();
		verify(client, never()).getMenu();
	}

	@Test
	public void staleSidebarCannotWriteIntoAnotherProfile()
	{
		when(config.getProfile().getId()).thenReturn(2L);
		plugin.changeColor(1L, "Goblin", OUTLINE_BORDER, Color.GREEN, true);
		plugin.setVisible(1L, "Goblin", false);
		plugin.setStyleEnabled(1L, "Goblin", TRUE_TILE, true);
		when(storage.load()).thenReturn(Collections.emptyMap());
		plugin.onProfileChanged(new ProfileChanged());
		plugin.remove(1L, "Goblin");
		verify(storage, never()).save(any());
		verify(storage, never()).remove(anyString());
		assertTrue(overlay.matches.isEmpty());
	}

	@Test
	public void individualStyleEditsStayWithTheActorThroughAFormChange()
	{
		plugin.setStyleEnabled(1L, "Goblin", TRUE_TILE, true);
		plugin.changeColor(1L, "Goblin", TILE_BORDER, Color.ORANGE, true);
		WorldView view = client.getTopLevelWorldView();
		when(first.getWorldView()).thenReturn(view);
		when(client.getWorldView(view.getId())).thenReturn(view);
		var npcs = view.npcs();
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule tag = plugin.selectOne(1L, first);
		assertTrue(tag.enabled.contains(TRUE_TILE));
		assertEquals(Color.ORANGE, tag.overrides.get(TILE_BORDER));
		clearInvocations(storage);
		plugin.setStyleEnabled(1L, tag.name, OUTLINE, false);
		plugin.changeColor(1L, tag.name, TILE_BORDER, Color.GREEN, true);
		plugin.setVisible(1L, tag.name, false);

		plugin.onNpcChanged(new NpcChanged(first, null));
		assertSame(tag, overlay.matches.get(first));
		assertFalse(tag.visible);
		assertFalse(tag.enabled.contains(OUTLINE));
		assertEquals(Color.BLUE, tag.overrides.get(OUTLINE_BORDER));
		assertTrue(tag.enabled.contains(TRUE_TILE));
		assertEquals(Color.GREEN, tag.overrides.get(TILE_BORDER));
		assertTrue(overlay.matches.get(second).visible);
		assertTrue(overlay.matches.get(second).enabled.contains(OUTLINE));
		assertEquals(Color.ORANGE, overlay.matches.get(second).overrides.get(TILE_BORDER));
		verify(storage, times(3)).save(tag);
	}

	@Test
	public void sidebarAcceptsEitherInputAndPreservesExistingColors()
	{
		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		HighlightsPanel sidebar = (HighlightsPanel) navigation.getValue().getPanel();
		doAnswer(call -> call.getArgument(0, BooleanSupplier.class).getAsBoolean())
			.when(clientThread).invokeLater(any(BooleanSupplier.class));
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		IndexDataBase configIndex = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(configIndex);
		when(configIndex.getFileIds(9)).thenReturn(new int[]{21, 35});
		NPCComposition cow = mock(NPCComposition.class), goblin = mock(NPCComposition.class);
		when(client.getNpcDefinition(21)).thenReturn(cow);
		when(client.getNpcDefinition(35)).thenReturn(goblin);
		when(cow.getName()).thenReturn("Cow");
		when(goblin.getName()).thenReturn("Goblin");

		plugin.addFromSidebar(sidebar, 1L, "  cow  ");
		plugin.addFromSidebar(sidebar, 1L, "21");
		verify(storage).save(argThat(rule -> rule.name.equals("Cow") && rule.overrides.isEmpty() && rule.enabled.contains(OUTLINE)));
		plugin.addFromSidebar(sidebar, 1L, "35");
		plugin.addFromSidebar(sidebar, 1L, "9999");
		plugin.addFromSidebar(sidebar, 2L, "Cow");
		verify(storage, never()).save(argThat(rule -> rule.name.equals("Goblin")));
		verify(storage).save(argThat(r -> r.name.equals(NameOutlines.definition(21)) && r.npcName.equals("Cow")));
		verify(storage).save(argThat(r -> r.name.equals(NameOutlines.definition(35)) && r.npcName.equals("Goblin")));
		verify(storage, times(3)).save(any());
		verify(storage).saveTagOrder(List.of("Goblin", "Cow", NameOutlines.definition(21), NameOutlines.definition(35)));
	}

	@Test
	public void individualColorFollowsOnlyTheClickedActorUntilDespawn()
	{
		WorldView view = client.getTopLevelWorldView();
		when(first.getWorldView()).thenReturn(view);
		when(client.getWorldView(view.getId())).thenReturn(view);
		var npcs = view.npcs();
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule tag = plugin.selectOne(1L, first);
		plugin.changeColor(1L, tag.name, OUTLINE_BORDER, Color.RED, true);
		assertEquals(Color.RED, overlay.matches.get(first).overrides.get(OUTLINE_BORDER));
		assertEquals(Color.BLUE, overlay.matches.get(second).overrides.get(OUTLINE_BORDER));
		verify(storage, times(2)).save(tag);
		plugin.remove(1L, tag.name);
		assertEquals(Color.BLUE, overlay.matches.get(first).overrides.get(OUTLINE_BORDER));
		tag = plugin.selectOne(1L, first);
		plugin.changeColor(1L, tag.name, OUTLINE_BORDER, Color.GREEN, true);

		plugin.onNpcChanged(new NpcChanged(first, null));
		assertEquals(Color.GREEN, overlay.matches.get(first).overrides.get(OUTLINE_BORDER));
		plugin.onNpcDespawned(new NpcDespawned(first));
		doReturn(second).when(npcs).byIndex(0);
		plugin.selectOne(1L, first); // stale open menu, same slot now belongs to another actor
		assertFalse(overlay.matches.containsKey(first));
		assertEquals(Color.BLUE, overlay.matches.get(second).overrides.get(OUTLINE_BORDER));
	}

	@Test
	public void savedAppearanceReusesLiveRulesButExternalChangesStillReload()
	{
		var npcs = client.getTopLevelWorldView().npcs();
		clearInvocations(npcs, storage);
		when(client.isClientThread()).thenReturn(true);
		ConfigChanged change = new ConfigChanged();
		change.setGroup(NameOutlines.GROUP);
		change.setKey(NameOutlines.key("Goblin"));
		doAnswer(call ->
		{
			plugin.onConfigChanged(change);
			return null;
		}).when(storage).save(any());
		plugin.setVisible(1, "Goblin", false);
		plugin.changeColor(1, "Goblin", OUTLINE_BORDER, Color.YELLOW, true);
		plugin.setStyleEnabled(1, "Goblin", TRUE_TILE, true);
		verify(storage, times(3)).save(any());
		verify(storage, never()).load();
		verify(npcs, never()).iterator();
		assertFalse(overlay.matches.get(first).visible);
		assertEquals(Color.YELLOW, overlay.matches.get(second).overrides.get(OUTLINE_BORDER));
		assertTrue(overlay.matches.get(second).enabled.contains(TRUE_TILE));

		NameOutlines.Rule external = new NameOutlines.Rule("Goblin", Color.ORANGE);
		when(storage.load()).thenReturn(Map.of(external.name, external));
		plugin.onConfigChanged(change);
		assertSame(external, overlay.matches.get(first));
		verify(storage).load();
	}

	@Test
	public void absentIndividualNeverRescansTheSceneOnIdleTicksOrUnrelatedNpcEvents()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		String key = new IndividualTag(NpcID.FAI_VARROCK_GUARD02, 9, false, new WorldPoint(3200, 3200, 0)).key();
		when(storage.load()).thenReturn(Map.of(key, new NameOutlines.Rule(key, Color.GREEN)));
		plugin.onProfileChanged(new ProfileChanged());
		clearInvocations(npcs);
		NPC cow = mock(NPC.class);
		when(cow.getId()).thenReturn(NpcID.COW);
		for (int tick = 1; tick <= 100; tick++)
		{
			when(client.getTickCount()).thenReturn(tick);
			if (tick > 50) plugin.onNpcSpawned(new NpcSpawned(cow));
			plugin.onGameTick(new GameTick());
			if (tick > 50) plugin.onNpcDespawned(new NpcDespawned(cow));
		}
		verify(npcs, never()).iterator();
		assertTrue(overlay.matches.isEmpty());
	}

	@Test
	public void individualReattachesAfterTeleportWithoutSpawnEventsAndThenAfterAnotherHop()
	{
		prepareFirstNpc();
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		Player player = mock(Player.class);
		when(client.getLocalPlayer()).thenReturn(player);
		WorldPoint home = new WorldPoint(3200, 3200, 0);
		when(player.getWorldLocation()).thenReturn(home);
		when(first.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
		NameOutlines.Rule tag = plugin.selectOne(1, first);
		plugin.changeColor(1, tag.name, OUTLINE_BORDER, Color.GREEN, true);
		plugin.onGameTick(new GameTick());

		doAnswer(call -> Collections.emptyIterator()).when(npcs).iterator();
		when(player.getWorldLocation()).thenReturn(new WorldPoint(3300, 3300, 0));
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		NPC returned = mock(NPC.class);
		when(returned.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
		when(returned.getWorldView()).thenReturn(view);
		when(returned.getIndex()).thenReturn(11);
		when(returned.getWorldLocation()).thenReturn(home);
		doAnswer(call -> List.of(returned).iterator()).when(npcs).iterator();
		when(player.getWorldLocation()).thenReturn(home);
		plugin.onGameTick(new GameTick());
		assertSame(tag, overlay.matches.get(returned));

		GameStateChanged state = mock(GameStateChanged.class);
		when(state.getGameState()).thenReturn(GameState.HOPPING, GameState.LOGGED_IN);
		plugin.onGameStateChanged(state);
		assertTrue(overlay.matches.isEmpty());
		doAnswer(call -> List.of(first).iterator()).when(npcs).iterator();
		plugin.onGameStateChanged(state);
		plugin.onGameTick(new GameTick());
		assertEquals(Set.of(first), overlay.matches.keySet());
		assertEquals(Color.GREEN, overlay.matches.get(first).overrides.get(OUTLINE_BORDER));
	}

	@Test
	public void retriesCheckOnlyLoadedCandidatesAndReconsiderAmbiguityOnDespawn()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		WorldPoint anchor = new WorldPoint(3200, 3200, 0);
		String key = new IndividualTag(NpcID.FAI_VARROCK_GUARD02, 9, false, anchor).key();
		when(storage.load()).thenReturn(Map.of(key, new NameOutlines.Rule(key, Color.GREEN)));
		plugin.onProfileChanged(new ProfileChanged());
		clearInvocations(npcs);
		for (NPC npc : List.of(first, second))
		{
			when(npc.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
			when(npc.getWorldView()).thenReturn(view);
			when(npc.getWorldLocation()).thenReturn(anchor);
			plugin.onNpcSpawned(new NpcSpawned(npc));
		}
		when(client.getTickCount()).thenReturn(1, 2, 3, 5);
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		when(first.getWorldLocation()).thenReturn(new WorldPoint(3206, 3200, 0));
		plugin.onNpcDespawned(new NpcDespawned(second));
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		when(first.getWorldLocation()).thenReturn(anchor);
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		plugin.onGameTick(new GameTick());
		assertEquals(key, overlay.matches.get(first).name);
		verify(npcs, never()).iterator();
	}

	@Test
	public void changingADefinitionRemovesItsOldClaimAndKeepsAnEstablishedBinding()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		WorldPoint anchor = new WorldPoint(3200, 3200, 0);
		String key = new IndividualTag(NpcID.FAI_VARROCK_GUARD02, 9, false, anchor).key();
		when(storage.load()).thenReturn(Map.of(key, new NameOutlines.Rule(key, Color.ORANGE)));
		plugin.onProfileChanged(new ProfileChanged());
		clearInvocations(npcs);
		for (NPC npc : List.of(first, second))
		{
			when(npc.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
			when(npc.getWorldView()).thenReturn(view);
			when(npc.getWorldLocation()).thenReturn(anchor);
			plugin.onNpcSpawned(new NpcSpawned(npc));
		}
		when(client.getTickCount()).thenReturn(1, 2, 3);
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());

		when(second.getId()).thenReturn(NpcID.COW);
		plugin.onNpcChanged(new NpcChanged(second, null));
		plugin.onGameTick(new GameTick());
		assertEquals(Set.of(first), overlay.matches.keySet());
		assertEquals(key, overlay.matches.get(first).name);
		clearInvocations(first);
		plugin.onNpcChanged(new NpcChanged(first, null));
		plugin.onGameTick(new GameTick());
		assertEquals(key, overlay.matches.get(first).name);
		verify(first, never()).getId();
		verify(npcs, never()).iterator();
	}

	@Test
	public void overlappingSpawnAnchorsWaitForAUniqueSlotMatch()
	{
		WorldView view = client.getTopLevelWorldView();
		WorldPoint anchor = new WorldPoint(3200, 3200, 0);
		String a = new IndividualTag(NpcID.FAI_VARROCK_GUARD02, 9, false, anchor).key();
		String b = new IndividualTag(NpcID.FAI_VARROCK_GUARD02, 10, false, new WorldPoint(3201, 3200, 0)).key();
		when(storage.load()).thenReturn(Map.of(a, new NameOutlines.Rule(a, Color.RED), b, new NameOutlines.Rule(b, Color.BLUE)));
		plugin.onProfileChanged(new ProfileChanged());
		when(first.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
		when(first.getWorldView()).thenReturn(view);
		when(first.getWorldLocation()).thenReturn(anchor);
		when(first.getIndex()).thenReturn(42);
		plugin.onNpcSpawned(new NpcSpawned(first));
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		plugin.onNpcDespawned(new NpcDespawned(first));
		when(second.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
		when(second.getWorldView()).thenReturn(view);
		when(second.getWorldLocation()).thenReturn(anchor);
		when(second.getIndex()).thenReturn(10);
		plugin.onNpcSpawned(new NpcSpawned(second));
		plugin.onGameTick(new GameTick());
		assertEquals(Set.of(second), overlay.matches.keySet());
		assertEquals(b, overlay.matches.get(second).name);
	}

	@Test
	public void singleTagReattachesAfterAHopWithADifferentSlotAndSurvivesReload()
	{
		when(storage.load()).thenReturn(Collections.emptyMap());
		plugin.onProfileChanged(new ProfileChanged());
		WorldView view = client.getTopLevelWorldView();
		when(first.getWorldView()).thenReturn(view);
		when(client.getWorldView(view.getId())).thenReturn(view);
		var npcs = view.npcs();
		doReturn(first).when(npcs).byIndex(0);
		plugin.selectOne(1L, first);
		assertEquals(Collections.singleton(first), overlay.matches.keySet());
		GameStateChanged hop = mock(GameStateChanged.class);
		when(hop.getGameState()).thenReturn(GameState.HOPPING);
		plugin.onGameStateChanged(hop);
		ArgumentCaptor<NameOutlines.Rule> saved = ArgumentCaptor.forClass(NameOutlines.Rule.class);
		verify(storage).save(saved.capture());
		NameOutlines.Rule tag = saved.getValue();
		when(storage.load()).thenReturn(Map.of(tag.name, tag.copyAs(tag.name)));
		NPC returned = mock(NPC.class);
		when(returned.getWorldView()).thenReturn(view);
		when(returned.getIndex()).thenReturn(95);
		when(returned.getWorldLocation()).thenReturn(new WorldPoint(3201, 3201, 0));
		when(second.getWorldView()).thenReturn(view);
		when(second.getWorldLocation()).thenReturn(new WorldPoint(3300, 3300, 0));
		doAnswer(call -> List.of(second, returned).iterator()).when(npcs).iterator();
		plugin.onNpcSpawned(new NpcSpawned(returned));
		plugin.onGameTick(new GameTick());
		assertEquals(Collections.singleton(returned), overlay.matches.keySet());
		when(hop.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		plugin.onGameStateChanged(hop);
		plugin.onProfileChanged(new ProfileChanged());
		assertEquals(Collections.singleton(returned), overlay.matches.keySet());
		assertEquals(tag.name, overlay.matches.get(returned).name);
	}

	@Test
	public void sameNameRulesHaveSeparateDefinitionAndIndividualScopes()
	{
		when(first.getId()).thenReturn(11);
		when(second.getId()).thenReturn(12);
		NameOutlines.Rule variant = new NameOutlines.Rule(NameOutlines.definition(11), Color.RED);
		NameOutlines.Rule family = new NameOutlines.Rule("Goblin", Color.BLUE);
		when(storage.load()).thenReturn(Map.of(variant.name, variant, family.name, family));
		plugin.onProfileChanged(new ProfileChanged());
		assertSame(variant, overlay.matches.get(first));
		assertSame(family, overlay.matches.get(second));
		WorldView view = client.getTopLevelWorldView();
		when(first.getWorldView()).thenReturn(view);
		when(client.getWorldView(view.getId())).thenReturn(view);
		var npcs = view.npcs();
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule one = plugin.selectOne(1, first);
		assertEquals(Color.RED, one.overrides.get(OUTLINE_BORDER));
		plugin.changeColor(1, one.name, OUTLINE_BORDER, Color.GREEN, true);
		assertSame(one, overlay.matches.get(first));
		assertEquals(Color.RED, variant.overrides.get(OUTLINE_BORDER));
		plugin.remove(1, one.name);
		assertSame(variant, overlay.matches.get(first));
	}

	@Test
	public void ambiguousNewSlotsAndReusedSlotsOnAnotherPlaneStayUnbound()
	{
		WorldView view = client.getTopLevelWorldView();
		IndividualTag spawn = new IndividualTag(42, 9, false, new WorldPoint(3200, 3200, 0));
		NameOutlines.Rule one = new NameOutlines.Rule(spawn.key(), Color.ORANGE);
		when(storage.load()).thenReturn(Map.of(one.name, one));
		for (NPC guard : List.of(first, second))
		{
			when(guard.getWorldView()).thenReturn(view);
			when(guard.getId()).thenReturn(42);
			when(guard.getWorldLocation()).thenReturn(spawn.anchor);
		}
		when(first.getIndex()).thenReturn(1);
		when(second.getIndex()).thenReturn(2);
		plugin.onProfileChanged(new ProfileChanged());
		assertTrue(overlay.matches.isEmpty());
		when(second.getIndex()).thenReturn(9);
		when(first.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, 1));
		when(second.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, 1));
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		when(second.getWorldLocation()).thenReturn(new WorldPoint(3204, 3200, 0));
		plugin.onGameTick(new GameTick());
		assertEquals(Collections.singleton(second), overlay.matches.keySet());
	}

	@Test
	public void savedRuleRebuildsAfterTravelAndRechecksLateSpawnNames()
	{
		WorldView view = client.getTopLevelWorldView();
		Player player = mock(Player.class);
		when(client.getLocalPlayer()).thenReturn(player);
		when(player.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, 0));
		plugin.onGameTick(new GameTick());
		var npcs = view.npcs();
		doAnswer(call -> Collections.emptyIterator()).when(npcs).iterator();
		when(player.getWorldLocation()).thenReturn(new WorldPoint(3000, 3000, 0));
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());

		// On return the scene already has actors, even without a fresh spawn callback.
		NPC returned = mock(NPC.class);
		when(returned.getName()).thenReturn("goblin");
		doAnswer(call -> List.of(returned).iterator()).when(npcs).iterator();
		when(player.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, 0));
		plugin.onGameTick(new GameTick());
		assertEquals(Color.BLUE, overlay.matches.get(returned).overrides.get(OUTLINE_BORDER));

		NPC lateName = mock(NPC.class);
		plugin.onNpcSpawned(new NpcSpawned(lateName));
		assertFalse(overlay.matches.containsKey(lateName));
		when(lateName.getName()).thenReturn("Goblin");
		plugin.onGameTick(new GameTick());
		assertEquals(Color.BLUE, overlay.matches.get(lateName).overrides.get(OUTLINE_BORDER));
	}

	@Test
	public void pastedAppearanceReplacesOnlyStylesAndSavedColors()
	{
		NameOutlines.Rule target = overlay.matches.get(first);
		target.groupId = "dungeon";
		target.visible = false;
		target.previewId = 14;
		target.setIncludedIds(Set.of(14));
		target.overrides.put(TILE_BORDER, Color.BLACK);
		NameOutlines.Rule source = new NameOutlines.Rule("Other NPC", EnumSet.of(TRUE_TILE));
		Color transparent = new Color(60, 90, 40, 55);
		source.overrides.put(TILE_FILL, transparent);
		source.overrides.put(OUTLINE_BORDER, Color.PINK);
		plugin.pasteAppearance(1, target.name, source);
		verify(storage).save(target);
		assertEquals(EnumSet.of(TRUE_TILE), target.enabled);
		assertEquals(Map.of(OUTLINE_BORDER, Color.PINK, TILE_FILL, transparent), target.overrides);
		assertFalse(target.visible);
		assertEquals("dungeon", target.groupId);
		assertEquals(Integer.valueOf(14), target.previewId);
		assertEquals(Set.of(14), target.includedIds());
	}

	@Test
	public void editFromMenuCanOpenAndDismissAHiddenSidebarWithoutChangingThePreference() throws Exception
	{
		when(settings.showSidebarIcon()).thenReturn(false);
		ConfigChanged change = new ConfigChanged();
		change.setGroup(NameOutlines.GROUP);
		change.setKey(AnotherNpcIndicatorConfig.SHOW_SIDEBAR_ICON);
		plugin.onConfigChanged(change);
		SwingUtilities.invokeAndWait(() -> {});
		ArgumentCaptor<NavigationButton> nav = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).removeNavigation(nav.capture());
		clearInvocations(toolbar);
		clickFirstNpc("Edit tag (ANI)");
		SwingUtilities.invokeAndWait(() -> {});
		SwingUtilities.invokeAndWait(() -> {});
		verify(toolbar).addNavigation(nav.getValue());
		verify(toolbar).openPanel(nav.getValue());
		SwingUtilities.invokeAndWait(nav.getValue().getPanel()::onDeactivate);
		verify(toolbar).removeNavigation(nav.getValue());
		verify(storage, never()).save(any());
	}

	@Test
	public void taggingAnExcludedFormAddsJustThatFormToTheExistingSelection()
	{
		NameOutlines.Rule goblin = overlay.matches.get(first);
		goblin.setIncludedIds(Set.of(11));
		when(first.getId()).thenReturn(12);
		clickFirstNpc("Tag (ANI)");
		assertEquals(Set.of(11, 12), goblin.includedIds());
		assertEquals(Color.BLUE, goblin.overrides.get(OUTLINE_BORDER));
		verify(storage).save(goblin);
	}

	@Test
	public void menuTogglesIdAndNameTagsIndependentlyAcrossReloads()
	{
		when(first.getId()).thenReturn(11);
		when(second.getId()).thenReturn(12);
		String id = NameOutlines.definition(11);
		Map<String, NameOutlines.Rule> saved = startWithEmptyStorage();
		doAnswer(call -> saved.remove(call.getArgument(0, String.class))).when(storage).remove(anyString());

		Map<String, Runnable> menu = firstNpcMenu();
		assertEquals(List.of("Tag (ANI)", "Tag-all (ANI)"), List.copyOf(menu.keySet()));
		menu.get("Tag (ANI)").run();
		assertEquals(Set.of(id), saved.keySet());
		assertEquals("Goblin", saved.get(id).npcName);
		assertEquals(Set.of(first), overlay.matches.keySet());
		NPC another = mock(NPC.class);
		when(another.getId()).thenReturn(11);
		plugin.onNpcSpawned(new NpcSpawned(another));
		assertEquals(id, overlay.matches.get(another).name);

		menu = firstNpcMenu();
		assertEquals(List.of("Un-tag (ANI)", "Tag-all (ANI)", "Edit tag (ANI)"), List.copyOf(menu.keySet()));
		menu.get("Tag-all (ANI)").run();
		assertEquals(Set.of(id, "Goblin"), saved.keySet());
		assertEquals(Integer.valueOf(11), saved.get("Goblin").previewId);
		assertEquals(id, overlay.matches.get(first).name);
		assertEquals("Goblin", overlay.matches.get(second).name);
		verify(storage).saveTagOrder(List.of(id, "Goblin"));
		menu = firstNpcMenu();
		assertEquals(List.of("Un-tag (ANI)", "Un-tag-all (ANI)", "Edit tag (ANI)"), List.copyOf(menu.keySet()));
		menu.get("Un-tag (ANI)").run();
		assertEquals(Set.of("Goblin"), saved.keySet());
		assertSame(overlay.matches.get(second), overlay.matches.get(first));
		verify(storage).saveTagOrder(List.of("Goblin"));

		menu = firstNpcMenu();
		assertEquals(List.of("Tag (ANI)", "Un-tag-all (ANI)", "Edit tag (ANI)"), List.copyOf(menu.keySet()));
		menu.get("Tag (ANI)").run();
		clickFirstNpc("Un-tag-all (ANI)");
		plugin.onProfileChanged(new ProfileChanged());
		assertEquals(Set.of(id), saved.keySet());
		assertEquals(Set.of(first), overlay.matches.keySet());
		clickFirstNpc("Un-tag (ANI)");
		assertTrue(saved.isEmpty());
		assertTrue(overlay.matches.isEmpty());
		verify(storage).saveTagOrder(List.of());
	}

	@Test
	public void untaggingBothScopesKeepsSeparateSpawnEditable()
	{
		when(first.getId()).thenReturn(11);
		when(second.getId()).thenReturn(12);
		NameOutlines.Rule id = new NameOutlines.Rule(NameOutlines.definition(11), Color.RED);
		NameOutlines.Rule name = overlay.matches.get(first);
		when(storage.load()).thenReturn(Map.of(id.name, id, name.name, name));
		plugin.onProfileChanged(new ProfileChanged());
		prepareFirstNpc();
		NameOutlines.Rule spawn = plugin.selectOne(1L, first);
		assertNotNull(spawn);
		clickFirstNpc("Un-tag (ANI)");
		clickFirstNpc("Un-tag-all (ANI)");
		assertEquals(Set.of(first), overlay.matches.keySet());
		assertSame(spawn, overlay.matches.get(first));
		assertEquals(Set.of("Tag (ANI)", "Tag-all (ANI)", "Edit tag (ANI)"), firstNpcMenu().keySet());
		verify(storage, never()).remove(spawn.name);
	}

	@Test
	public void menuCanRemoveOneCheckedFormAndRestoreAllWithoutLosingSettings()
	{
		when(first.getId()).thenReturn(11);
		when(second.getId()).thenReturn(12);
		NameOutlines.Rule goblin = overlay.matches.get(first);
		goblin.setIncludedIds(Set.of(11, 12));
		goblin.previewId = 12;
		goblin.groupId = "cave";
		goblin.visible = false;
		clickFirstNpc("Un-tag (ANI)");
		assertEquals(Set.of(12), goblin.includedIds());
		assertEquals(Set.of(second), overlay.matches.keySet());
		clickFirstNpc("Tag-all (ANI)");
		assertNull(goblin.includedIds());
		assertEquals(Set.of(first, second), overlay.matches.keySet());
		assertEquals(Integer.valueOf(12), goblin.previewId);
		assertEquals("cave", goblin.groupId);
		assertFalse(goblin.visible);
		assertEquals(Color.BLUE, goblin.overrides.get(OUTLINE_BORDER));
		verify(storage, times(2)).save(goblin);
		verify(storage, never()).remove(anyString());
	}

	@Test
	public void unnamedNpcsOnlyOfferIdActionsAndSupportOlderFormTags()
	{
		when(first.getName()).thenReturn("null");
		when(first.getId()).thenReturn(11);
		String oldKey = NameOutlines.family("", 11);
		when(storage.load()).thenReturn(Map.of(oldKey, new NameOutlines.Rule(oldKey, Color.RED)));
		plugin.onProfileChanged(new ProfileChanged());
		Map<String, Runnable> menu = firstNpcMenu();
		assertEquals(Set.of("Un-tag (ANI)", "Edit tag (ANI)"), menu.keySet());
		menu.get("Un-tag (ANI)").run();
		verify(storage).remove(oldKey);
		menu = firstNpcMenu();
		assertEquals(Set.of("Tag (ANI)"), menu.keySet());
		menu.get("Tag (ANI)").run();
		verify(storage).save(argThat(rule -> rule.name.equals(NameOutlines.definition(11)) && rule.npcName.isEmpty()));
	}

	@Test
	public void staleUntagAllCannotDeleteARestrictedOrReplacedTag()
	{
		NameOutlines.Rule original = overlay.matches.get(first);
		Map<String, Runnable> menu = firstNpcMenu();
		original.setIncludedIds(Set.of(11));
		menu.get("Un-tag-all (ANI)").run();
		original.setIncludedIds(null);
		NameOutlines.Rule replacement = new NameOutlines.Rule("Goblin", Color.GREEN);
		when(storage.load()).thenReturn(Map.of(replacement.name, replacement));
		plugin.onProfileChanged(new ProfileChanged());
		menu.get("Un-tag-all (ANI)").run();
		verify(storage, never()).remove(anyString());
		assertSame(replacement, overlay.matches.get(first));
	}

	@Test
	public void staleMenuCannotTagAnotherFormOrRemoveFromAnotherProfile()
	{
		Map<String, Runnable> menu = firstNpcMenu();
		when(first.getId()).thenReturn(99);
		menu.get("Tag (ANI)").run();
		menu = firstNpcMenu();
		when(config.getProfile().getId()).thenReturn(2L);
		menu.get("Un-tag-all (ANI)").run();
		verify(storage, never()).save(any());
		verify(storage, never()).remove(anyString());
	}

	private void clickFirstNpc(String expectedOption)
	{
		Map<String, Runnable> menu = firstNpcMenu();
		assertTrue("Expected " + expectedOption + " in " + menu.keySet(), menu.containsKey(expectedOption));
		menu.get(expectedOption).run();
	}

	@SuppressWarnings("unchecked")
	private Map<String, Runnable> firstNpcMenu()
	{
		prepareFirstNpc();
		Menu root = mock(Menu.class);
		MenuEntry target = mock(MenuEntry.class);
		List<MenuEntry> actions = new ArrayList<>();
		when(client.getMenu()).thenReturn(root);
		when(client.isKeyPressed(KeyCode.KC_SHIFT)).thenReturn(true);
		when(target.getType()).thenReturn(MenuAction.EXAMINE_NPC);
		when(target.getNpc()).thenReturn(first);
		when(root.createMenuEntry(anyInt())).thenAnswer(call ->
		{
			MenuEntry action = mock(MenuEntry.class, RETURNS_SELF);
			// -1 is the top of the displayed menu, -2 the next row, and so on.
			actions.add(-call.getArgument(0, Integer.class) - 1, action);
			return action;
		});
		plugin.onMenuEntryAdded(new MenuEntryAdded(target));
		Map<String, Runnable> menu = new LinkedHashMap<>();
		for (MenuEntry action : actions)
		{
			ArgumentCaptor<String> label = ArgumentCaptor.forClass(String.class);
			ArgumentCaptor<Consumer<MenuEntry>> click = ArgumentCaptor.forClass(Consumer.class);
			verify(action).setOption(label.capture());
			verify(action).onClick(click.capture());
			assertNull(menu.put(label.getValue(), () -> click.getValue().accept(action)));
		}
		return menu;
	}

	private void prepareFirstNpc()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		when(client.getWorldView(view.getId())).thenReturn(view);
		when(first.getWorldView()).thenReturn(view);
		doReturn(first).when(npcs).byIndex(0);
	}

	private Map<String, NameOutlines.Rule> startWithEmptyStorage()
	{
		Map<String, NameOutlines.Rule> saved = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		when(storage.load()).thenAnswer(call -> new TreeMap<>(saved));
		plugin.onProfileChanged(new ProfileChanged());
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(NameOutlines.GROUP);
		changed.setKey(NameOutlines.PREFIX + "test");
		doAnswer(call ->
		{
			NameOutlines.Rule rule = call.getArgument(0);
			saved.put(rule.name, rule.copyAs(rule.name));
			plugin.onConfigChanged(changed);
			return null;
		}).when(storage).save(any());
		return saved;
	}

	@Test
	@SuppressWarnings("unchecked")
	public void menuAndSidebarRulesBothReapplyInTheReturningWorldView()
	{
		when(settings.defaultStyles()).thenReturn(AnotherNpcIndicatorConfig.DefaultStyles.BOTH);
		Map<String, NameOutlines.Rule> saved = startWithEmptyStorage();
		clickFirstNpc("Tag-all (ANI)");
		assertEquals(EnumSet.of(OUTLINE, TRUE_TILE), saved.get("Goblin").enabled);
		assertTrue(saved.get("Goblin").overrides.isEmpty());
		assertNull(saved.get("Goblin").includedIds());

		ArgumentCaptor<NavigationButton> navigation = ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(navigation.capture());
		doAnswer(call -> call.getArgument(0, BooleanSupplier.class).getAsBoolean())
			.when(clientThread).invokeLater(any(BooleanSupplier.class));
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		when(index.getFileIds(9)).thenReturn(new int[]{21});
		NPCComposition cow = mock(NPCComposition.class);
		when(client.getNpcDefinition(21)).thenReturn(cow);
		when(cow.getName()).thenReturn("Cow");
		plugin.addFromSidebar((HighlightsPanel) navigation.getValue().getPanel(), 1L, "21");
		assertEquals(EnumSet.of(OUTLINE, TRUE_TILE), saved.get(NameOutlines.definition(21)).enabled);
		plugin.changeColor(1L, NameOutlines.definition(21), OUTLINE_BORDER, Color.ORANGE, true);

		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		plugin.onWorldViewUnloaded(new WorldViewUnloaded(view));
		doAnswer(call -> Collections.emptyIterator()).when(npcs).iterator();
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		NPC newGoblin = mock(NPC.class), newCow = mock(NPC.class);
		when(newGoblin.getName()).thenReturn("Goblin");
		when(newCow.getId()).thenReturn(21);
		doAnswer(call -> List.of(newGoblin, newCow).iterator()).when(npcs).iterator();
		plugin.onWorldViewLoaded(new WorldViewLoaded(view));
		plugin.onGameTick(new GameTick());
		assertEquals(Color.CYAN, overlay.matches.get(newGoblin).color(OUTLINE_BORDER, overlay.defaultColors));
		assertEquals(Color.ORANGE, overlay.matches.get(newCow).overrides.get(OUTLINE_BORDER));
	}

	@Test
	public void individualTagUsesNewTagStyleAndFollowsDefaultsExceptWhereOverridden()
	{
		when(storage.load()).thenReturn(Collections.emptyMap());
		plugin.onProfileChanged(new ProfileChanged());
		when(settings.defaultStyles()).thenReturn(AnotherNpcIndicatorConfig.DefaultStyles.TRUE_TILE);
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		when(client.getWorldView(view.getId())).thenReturn(view);
		when(first.getWorldView()).thenReturn(view);
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule tag = plugin.selectOne(1L, first);
		assertEquals(EnumSet.of(TRUE_TILE), tag.enabled);
		assertTrue(tag.overrides.isEmpty());
		plugin.changeColor(1L, tag.name, TILE_BORDER, Color.RED, true);

		Color fill = new Color(18, 52, 86, 30);
		when(settings.tileFill()).thenReturn(fill);
		when(settings.tileBorder()).thenReturn(Color.PINK);
		ConfigChanged changed = new ConfigChanged();
		changed.setGroup(NameOutlines.GROUP);
		changed.setKey("tileFill");
		plugin.onConfigChanged(changed);
		assertEquals(fill, tag.color(TILE_FILL, overlay.defaultColors));
		assertEquals(Color.RED, tag.color(TILE_BORDER, overlay.defaultColors));
		plugin.changeColor(1L, tag.name, TILE_BORDER, null, true);
		assertEquals(Color.PINK, tag.color(TILE_BORDER, overlay.defaultColors));
		assertTrue(tag.overrides.isEmpty());
	}

	@Test
	public void savedIndividualReattachesAfterSceneUnloadAndRemainsEditableWhileAway()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		when(client.getWorldView(view.getId())).thenReturn(view);
		when(first.getWorldView()).thenReturn(view);
		when(first.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, 0));
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule tag = plugin.selectOne(1L, first);
		plugin.onNpcDespawned(new NpcDespawned(first));
		plugin.onWorldViewUnloaded(new WorldViewUnloaded(view));
		doAnswer(call -> Collections.emptyIterator()).when(npcs).iterator();
		plugin.onGameTick(new GameTick());
		assertTrue(overlay.matches.isEmpty());
		plugin.changeColor(1L, tag.name, OUTLINE_BORDER, Color.GREEN, true);

		NPC distantGoblin = mock(NPC.class);
		when(distantGoblin.getWorldView()).thenReturn(view);
		when(distantGoblin.getName()).thenReturn("Goblin");
		clearInvocations(npcs);
		when(distantGoblin.getWorldLocation()).thenReturn(new WorldPoint(3000, 3000, 0));
		plugin.onNpcSpawned(new NpcSpawned(distantGoblin));
		plugin.onGameTick(new GameTick());
		verify(npcs, never()).iterator();
		assertEquals(Color.BLUE, overlay.matches.get(distantGoblin).overrides.get(OUTLINE_BORDER));
		plugin.onNpcDespawned(new NpcDespawned(distantGoblin));

		NPC returned = mock(NPC.class);
		when(returned.getName()).thenReturn("Goblin");
		when(returned.getWorldView()).thenReturn(view);
		when(returned.getWorldLocation()).thenReturn(new WorldPoint(3203, 3201, 0));

		doAnswer(call -> List.of(returned, second).iterator()).when(npcs).iterator();
		GameStateChanged arrival = mock(GameStateChanged.class);
		when(arrival.getGameState()).thenReturn(GameState.LOGGED_IN);
		plugin.onGameStateChanged(arrival);
		plugin.onGameTick(new GameTick());
		assertEquals(Color.GREEN, overlay.matches.get(returned).overrides.get(OUTLINE_BORDER));
		assertEquals(Color.BLUE, overlay.matches.get(second).overrides.get(OUTLINE_BORDER));

		plugin.onNpcDespawned(new NpcDespawned(returned));
		plugin.remove(1L, tag.name);
		plugin.onNpcSpawned(new NpcSpawned(returned));
		assertEquals(Color.BLUE, overlay.matches.get(returned).overrides.get(OUTLINE_BORDER));
	}

	@Test
	public void witnessedDespawnWaitsForTheCurrentSlotDespiteNearbyGuardAndSettingsReload()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		WorldPoint anchor = new WorldPoint(3200, 3200, 0);
		NPC returned = mock(NPC.class);
		for (NPC actor : List.of(first, second, returned))
		{
			when(actor.getId()).thenReturn(NpcID.FAI_VARROCK_GUARD02);
			when(actor.getWorldView()).thenReturn(view);
		}
		when(first.getIndex()).thenReturn(21);
		when(second.getIndex()).thenReturn(22);
		when(returned.getIndex()).thenReturn(21);
		when(returned.getWorldLocation()).thenReturn(anchor);
		// The saved slot came from another world. The current actor binds by location.
		String key = new IndividualTag(NpcID.FAI_VARROCK_GUARD02, 30, false, anchor).key();
		when(storage.load()).thenReturn(Map.of(key, new NameOutlines.Rule(key, Color.GREEN)));
		doAnswer(call -> List.of(first).iterator()).when(npcs).iterator();
		plugin.onProfileChanged(new ProfileChanged());
		assertEquals(key, overlay.matches.get(first).name);
		when(second.getWorldLocation()).thenReturn(new WorldPoint(3201, 3200, 0));
		plugin.onNpcSpawned(new NpcSpawned(second));
		plugin.onGameTick(new GameTick());
		plugin.onNpcDespawned(new NpcDespawned(first));
		plugin.onGameTick(new GameTick());
		assertFalse(overlay.matches.containsKey(second));
		doAnswer(call -> List.of(second).iterator()).when(npcs).iterator();
		plugin.onProfileChanged(new ProfileChanged());
		assertFalse(overlay.matches.containsKey(second));
		plugin.onNpcSpawned(new NpcSpawned(returned));
		plugin.onGameTick(new GameTick());
		assertEquals(Set.of(returned), overlay.matches.keySet());
		plugin.onNpcDespawned(new NpcDespawned(returned));
		GameStateChanged hop = mock(GameStateChanged.class);
		when(hop.getGameState()).thenReturn(GameState.HOPPING, GameState.LOGGED_IN);
		plugin.onGameStateChanged(hop);
		plugin.onGameStateChanged(hop);
		plugin.onGameTick(new GameTick());
		assertEquals(key, overlay.matches.get(second).name);
	}

	@Test
	public void witnessedDespawnDoesNotTransferToAnotherGoblinInTheSameSlot()
	{
		WorldView view = client.getTopLevelWorldView();
		var npcs = view.npcs();
		when(client.getWorldView(view.getId())).thenReturn(view);
		when(first.getWorldView()).thenReturn(view);
		WorldPoint tile = new WorldPoint(3200, 3200, 0);
		when(first.getWorldLocation()).thenReturn(tile);
		Player player = mock(Player.class);
		when(client.getLocalPlayer()).thenReturn(player);

		when(player.getWorldLocation()).thenReturn(tile);
		doReturn(first).when(npcs).byIndex(0);
		NameOutlines.Rule tag = plugin.selectOne(1L, first);
		plugin.changeColor(1L, tag.name, OUTLINE_BORDER, Color.GREEN, true);
		plugin.onGameTick(new GameTick());

		plugin.onNpcDespawned(new NpcDespawned(first));
		when(second.getWorldView()).thenReturn(view);
		plugin.onNpcSpawned(new NpcSpawned(second));
		plugin.onGameTick(new GameTick());
		assertEquals(Color.BLUE, overlay.matches.get(second).overrides.get(OUTLINE_BORDER));
		verify(storage, times(2)).save(tag);
	}
}
