package com.anothernpcindicator;

import com.google.gson.Gson;
import com.google.inject.Guice;

/** Supply the codec dependencies without starting the RuneLite client. */
final class TestJson
{
	static final Gson GSON = Guice.createInjector().getInstance(Gson.class);

	private TestJson() {}
}
