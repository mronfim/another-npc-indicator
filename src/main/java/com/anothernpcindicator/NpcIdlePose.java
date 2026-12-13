package com.anothernpcindicator;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * Reads the standing sequence from an NPC config using RuneLite's
 * <a href="https://github.com/runelite/runelite/blob/master/cache/src/main/java/net/runelite/cache/definitions/loaders/NpcLoader.java">NPC cache format</a>.
 * The live actor exposes its idle sequence directly.
 */
final class NpcIdlePose
{
	static int fromDefinition(byte[] data)
	{
		if (data == null) return -1;
		ByteBuffer input = ByteBuffer.wrap(data);
		try
		{
			while (input.hasRemaining())
			{
				int field = Byte.toUnsignedInt(input.get());
				switch (field)
				{
					case 13: // Standing sequence
						int sequence = Short.toUnsignedInt(input.getShort());
						return sequence == 65535 ? -1 : sequence;
					case 12: case 100: case 101:
						skip(input, 1);
						break;
					case 14: case 15: case 16: case 18: case 42:
					case 74: case 75: case 76: case 77: case 78: case 79:
					case 95: case 97: case 98: case 103: case 114: case 116:
					case 124: case 126: case 146:
						skip(input, 2);
						break;
					case 17: case 115: case 117: // Four directional sequences
						skip(input, 8);
						break;
					case 93: case 99: case 107: case 109: case 111: case 122:
					case 123: case 129: case 130: case 145: case 147:
						break; // Flags without a payload
					case 1: case 60: // Short model IDs
						skip(input, 2 * Byte.toUnsignedInt(input.get()));
						break;
					case 40: case 41: case 61: case 62: // Color/texture pairs or wide model IDs
						skip(input, 4 * Byte.toUnsignedInt(input.get()));
						break;
					case 2: case 30: case 31: case 32: case 33: case 34:
						skipString(input);
						break;
					case 251: case 252: case 253: // Sub-options and conditional options
						skip(input, field == 251 ? 2 : field == 252 ? 13 : 15);
						skipString(input);
						break;
					case 106: case 118: // Transform selectors and alternate definitions
						skip(input, field == 106 ? 4 : 6);
						skip(input, 2 * (1 + Byte.toUnsignedInt(input.get())));
						break;
					case 102: // Each set bit has one archive ID and one sprite index.
						for (int mask = Byte.toUnsignedInt(input.get()); mask != 0; mask >>>= 1)
						{
							if ((mask & 1) == 0) continue;
							skip(input, input.get(input.position()) < 0 ? 4 : 2);
							skip(input, input.get(input.position()) < 0 ? 2 : 1);
						}
						break;
					case 249:
						for (int count = Byte.toUnsignedInt(input.get()); count > 0; count--)
						{
							int type = Byte.toUnsignedInt(input.get());
							skip(input, 3); // Parameter ID
							if (type == 1) skipString(input);
							else if (type == 0 || type == 2) skip(input, type == 2 ? 8 : 4);
							else return -1;
						}
						break;
					default:
						return -1; // End of definition or an unknown layout.
				}
			}
		}
		catch (BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException incomplete)
		{
			return -1;
		}
		return -1;
	}

	private static void skip(ByteBuffer input, int bytes)
	{
		input.position(input.position() + bytes);
	}

	private static void skipString(ByteBuffer input)
	{
		while (input.get() != 0)
		{
			// Cache strings are NUL-terminated.
		}
	}
}
