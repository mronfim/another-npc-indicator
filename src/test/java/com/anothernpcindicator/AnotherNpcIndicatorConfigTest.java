package com.anothernpcindicator;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.runelite.client.config.ConfigDescriptor;
import net.runelite.client.config.ConfigItemDescriptor;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigSectionDescriptor;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

public class AnotherNpcIndicatorConfigTest
{
	private final ConfigDescriptor config = mock(ConfigManager.class, CALLS_REAL_METHODS)
		.getConfigDescriptor(new AnotherNpcIndicatorConfig() {});

	@Test
	public void onlyGeneralStartsOpenAndStylesFollowSidebarOrder()
	{
		List<ConfigSectionDescriptor> sections = new ArrayList<>(config.getSections());
		assertEquals(1 + HighlightStyle.values().length, sections.size());
		assertEquals("General", sections.get(0).name());
		assertFalse(sections.get(0).getSection().closedByDefault());
		for (HighlightStyle style : HighlightStyle.values())
		{
			ConfigSectionDescriptor section = sections.get(style.ordinal() + 1);
			assertEquals(style.label, section.name());
			assertTrue(section.name(), section.getSection().closedByDefault());
		}
	}

	@Test
	public void eachStyleKeepsItsSavedKeysAndOnlyItsApplicableControls()
	{
		assertKeys("General", "showSidebarIcon", "showNpcPreviews", "defaultStyles");
		assertKeys("Outline", "outlineBorder", "outlineWidth");
		assertKeys("True tile", "tileBorder", "tileFill", "trueTileWidth");
		assertKeys("Tile", "movingTileBorder", "movingTileFill", "tileWidth");
		assertKeys("Southwest tile", "swTileBorder", "swTileFill", "swTileWidth");
		assertKeys("Southwest true tile", "swTrueTileBorder", "swTrueTileFill", "swTrueTileWidth");
		assertKeys("Hull", "hullBorder", "hullFill", "hullWidth");
		assertKeys("Area", "areaFill");
		assertKeys("Clickbox", "clickboxBorder", "clickboxFill", "clickboxWidth");
	}

	private void assertKeys(String name, String... keys)
	{
		String section = config.getSections().stream().filter(s -> name.equals(s.name())).findFirst().orElseThrow().key();
		List<ConfigItemDescriptor> items = config.getItems().stream()
			.filter(item -> section.equals(item.getItem().section())).collect(Collectors.toList());
		assertEquals(name, List.of(keys), items.stream().map(ConfigItemDescriptor::key).collect(Collectors.toList()));
		for (ConfigItemDescriptor item : items)
		{
			if (item.key().endsWith("Width"))
			{
				assertEquals("Border Thickness", item.name());
				assertEquals(1, item.getRange().min());
				assertEquals(BorderWidths.MAX, item.getRange().max());
			}
			else if (item.key().endsWith("Border") || item.key().endsWith("Fill"))
			{
				assertEquals(item.key().endsWith("Border") ? "Default Border Color" : "Default Fill Color", item.name());
				assertNotNull(item.getAlpha());
			}
		}
	}
}
