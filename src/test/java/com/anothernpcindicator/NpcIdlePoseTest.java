package com.anothernpcindicator;

import org.junit.Test;
import static org.junit.Assert.*;

public class NpcIdlePoseTest
{
	@Test
	public void readsTheStandingSequenceAtAFieldBoundary()
	{
		// Model IDs, walking sequences and menu strings can all contain the byte 13.
		byte[] fields = {61, 1, 0, 0, 13, 0, 17, 0, 13, 0, 1, 0, 2, 0, 3,
			30, 65, 13, 0, 13, 27, 105, 0};
		assertEquals(7017, NpcIdlePose.fromDefinition(fields));
	}

	@Test
	public void absentUnknownAndTruncatedRecordsHaveNoPose()
	{
		assertEquals(-1, NpcIdlePose.fromDefinition(null));
		assertEquals(-1, NpcIdlePose.fromDefinition(new byte[]{95, 0, 13, 0}));
		assertEquals(-1, NpcIdlePose.fromDefinition(new byte[]{13, -1, -1}));
		assertEquals(-1, NpcIdlePose.fromDefinition(new byte[]{13, 4}));
		assertEquals(-1, NpcIdlePose.fromDefinition(new byte[]{61, 4, 13, 0, 1}));
		assertEquals(-1, NpcIdlePose.fromDefinition(new byte[]{102, 1}));
		assertEquals(-1, NpcIdlePose.fromDefinition(new byte[]{(byte) 200, 13, 0, 70, 0}));
	}
}
