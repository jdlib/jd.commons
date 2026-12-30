/*
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 *
 * Copyright the original author or authors.
 */
package jd.commons.config;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import static jd.commons.io.fluent.FluentIO.*;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import javax.naming.CommunicationException;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NameNotFoundException;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import jd.commons.mock.Mock;


public class ConfigTest
{
	@Test
	public void testImmutableConfig()
	{
		MapConfig mc = new MapConfig();
		Config im    = mc.immutable();
		not().expectSame(im, mc);
		expectSame(im, im.immutable());
		expectInstance(HashMap.class, mc.getMap());

		ConfigActual.of(im)
			.immutable(true)
			.contains("a", false)
			.get("a", null)
			.keys()
			.toString("Config[readonly->map]");
	}


	@Test
	public void testJndiConfig()
	{
		Context context = Mock.mock(Context.class)
			.when("lookup", "a").thenReturn("1")
			.when("lookup", "b").thenReturn(null)
			.when("lookup", "c").thenThrow(new NameNotFoundException("invalid key"))
			.when("lookup", "d").thenThrow(new CommunicationException("io"))
			.create();

		JndiConfig jc = new JndiConfig(context);
		expectSame(context, jc.getContext());

		ConfigActual.of(jc)
			.immutable(true)
			.contains("a", true)
			.contains("b", false)
			.get("a", "1")
			.get("b", null)
			.get("c", null)
			.keys()
			.toString("Config[jndi]");

		expectError(() -> jc.get("d"))
			.isA(IllegalStateException.class)
			.cause().isA(CommunicationException.class);
	}


	@Test
	public void testJndiConfigCreate() throws Exception
	{
		InitialContext ic = new InitialContext();

		expectNull(JndiConfig.createOrNull(null));
		expectSame(ic, JndiConfig.createOrNull(ic).getContext());

		expectSame(ImmutableConfig.EMPTY, JndiConfig.createOrEmpty(null));
		expectSame(ic, expectInstance(JndiConfig.class, JndiConfig.createOrEmpty(ic)).getContext());
	}


	@Test
	public void testConcat()
	{
		Config c1 = new MapConfig();
		c1.setValue("a", "a1");
		Config c2 = new MapConfig();
		c2.setValue("a", "a2");
		c2.setValue("b", "b2");
		Config c3 = new MapConfig();
		c3.setValue("c", "c3");

		ConfigActual.of(Config.concat(c1, c2))
			.immutable(true)
			.contains("a", true)
			.contains("b", true)
			.contains("c", false)
			.get("a", "a1")
			.get("b", "b2")
			.get("c", null)
			.toString("Config[map | map]")
			.keys("a", "b");

		ConfigActual.of(Config.concat(c2, c1))
			.get("a", "a2")
			.get("b", "b2");

		ConfigActual.of(Config.concat(c1, c2, c3))
			.immutable(true)
			.contains("a", true)
			.contains("b", true)
			.contains("c", true)
			.get("a", "a1")
			.get("b", "b2")
			.get("c", "c3")
			.toString("Config[map | map | map]")
			.keys("a", "b", "c");

		ConfigActual.of(Config.concat())
			.keys();
	}


	@Test
	public void testMapConfig()
	{
		Config c = MapConfig.getenv();
		Map.Entry<String,String> envEntry = System.getenv().entrySet().iterator().next();
		expectEqual(envEntry.getValue(), c.getValue(envEntry.getKey()));
		expectFalse(c.contains(envEntry.getKey() + "sillysuffix"));

		ConfigActual.of(new MapConfig().set("a").to(1))
			.get("a", "1")
			.keys("a")
			.immutable(false)
			.clear()
			.get("a", null);

		HashMap<String,String> hasNullKeys = new HashMap<>();
		hasNullKeys.put("a", "1");
		hasNullKeys.put(null, null);
		ConfigActual.of(new MapConfig(hasNullKeys))
			.keys("a");
	}


	@Test
	public void testMapConfigSetNullRemoves()
	{
		Map<String,String> backingMap = new HashMap<>();
		backingMap.put("a", "1");
		backingMap.put("b", "2");

		MapConfig c = new MapConfig(backingMap);
		expectTrue(c.contains("a"));
		c.remove("a");
		expectFalse(c.contains("a"));

		expectTrue(c.contains("b"));
		c.setValue("b", null);
		expectFalse(c.contains("v"));
	}



	@Test
	public void testMapConfigWithNullValues()
	{
		Map<String,String> backingMap = new HashMap<>();
		backingMap.put("a", "1");
		backingMap.put("b", null);
		expectTrue(backingMap.containsKey("b"));

		ConfigActual.of(new MapConfig(backingMap))
			.get("b", null)
			.contains("b", false);
	}


	@Test
	public void testPrefixedConfig()
	{
		Config mc = new MapConfig();
		mc.setValue("a.d.g", "adg").setValue("a.d.h", "adh").setValue("a.e.g", "aeg");
		Config p1 = mc.prefix("a.");
		ConfigActual.of(p1)
			.contains("d.g", true)
			.contains("d.x", false)
				.immutable(false)
			.get("d.g", "adg")
			.keys("d.g", "d.h", "e.g")
			.toString("Config[\"a.\"->map]");

		ConfigActual.of(mc.prefix("a.d.g"))
			.keys(); // also "a.d.g" which equals the prefix is filtered out

		Config p2 = p1.prefix("d.");
		ConfigActual.of(p2)
			.get("g", "adg")
			.set("g", "xxx")
			.get("g", "xxx")
			.keys("g", "h")
			.remove("1")
			.get("1", null)
			.toString("Config[\"a.d.\"->map]");
	}


	@Test
	public void testPrefixedConfigClear()
	{
		Config mc = new MapConfig();
		mc.setValue("a.x", "1").setValue("b.y", "2");

		Config pa = mc.prefix("a.");

		expectThat(mc.keys()).elems$("a.x", "b.y");
		expectThat(pa.keys()).elems$("x");

		pa.clear();
		expectThat(mc.keys()).elems$("b.y");
		expectThat(pa.keys()).elems$();
	}



	@Test
	public void testPropsConfig() throws Exception
	{
		expectEqual(System.getProperty("user.dir"), PropsConfig.system().getValue("user.dir"));

		PropsConfig pc = new PropsConfig();
		expectNotNull(pc.getProperties());
		pc.setValue("a", "1");
		ConfigActual.of(pc)
			.contains("a", true)
			.contains("b", false)
			.set("b", "2")
			.get("b", "2")
			.remove("b")
			.get("b", null)
			.immutable(false)
			.keys("a")
			.toString("Config[props]")
			.clear()
			.get("a", null);

		byte[] propsBytes  = pc.write().comment("hello").asLatin1().toByteArray();
		byte[] xmlUtf8Bytes= pc.write().xml(StandardCharsets.UTF_8).toByteArray();
		ByteArrayOutputStream lat1Out = new ByteArrayOutputStream();
		pc.write().xml(StandardCharsets.ISO_8859_1).to(() -> lat1Out);
		byte[] xmlLat1Bytes=  lat1Out.toByteArray();
		expectThat(xmlUtf8Bytes).not().equal(xmlLat1Bytes);
		byte[] propsEscBytes = pc.write().comment("hello").asLatin1().toByteArray();
		expectThat(withoutTimestamp(propsBytes)).equal(withoutTimestamp(propsEscBytes));

		PropsConfig pcread1a = PropsConfig.readProps().asLatin1().from(propsBytes);
		PropsConfig pcread1b = PropsConfig.readProps().asLatin1().from(Bytes.from(propsBytes));
		PropsConfig pcread1c = PropsConfig.readProps().asAscii().from(Bytes.from(propsBytes));
		PropsConfig pcread1d = PropsConfig.readProps().fromString(new String(propsBytes, StandardCharsets.ISO_8859_1));
		PropsConfig pcread2  = PropsConfig.readProps().xml().from(xmlUtf8Bytes);

		expectEqual(pc.getProperties(), pcread1a.getProperties());
		expectEqual(pc.getProperties(), pcread1b.getProperties());
		expectEqual(pc.getProperties(), pcread1c.getProperties());
		expectEqual(pc.getProperties(), pcread1d.getProperties());
		expectEqual(pc.getProperties(), pcread2.getProperties());
	}


	@Test
	public void testPropsConfigReadCharset() throws Exception
	{
		String line = "name=J\u00fcrgen\n";
		byte[] utf8 = line.getBytes(StandardCharsets.UTF_8);
		byte[] latin1 = line.getBytes(StandardCharsets.ISO_8859_1);

		// chars need no charset
		expectPropsName(PropsConfig.readProps().fromString(line));
		expectPropsName(PropsConfig.readProps().from(new StringReader(line)));

		// byte sources require the caller to specify a charset
		expectPropsName(PropsConfig.readProps().asUtf8().from(utf8));
		expectPropsName(PropsConfig.readProps().asLatin1().from(latin1));
		expectEqual("J\u00c3\u00bcrgen", PropsConfig.readProps().asLatin1().from(utf8).get("name").value());

		// charset and error mode can be given in either order
		expectPropsName(PropsConfig.readProps().asUtf8().unchecked().from(utf8));
		expectPropsName(PropsConfig.readProps().unchecked().asUtf8().from(utf8));

		// read() fills an existing config
		PropsConfig pc = new PropsConfig();
		pc.setValue("alpha", "1");
		expectSame(pc, pc.read().asUtf8().from(utf8));
		expectPropsName(pc);
		expectEqual("1", pc.getValue("alpha"));
	}


	private static void expectPropsName(PropsConfig config)
	{
		expectEqual("J\u00fcrgen", config.get("name").value());
	}


	@Test
	public void testPropsConfigWriteCharset() throws Exception
	{
		PropsConfig pc = new PropsConfig();
		pc.setValue("name", "J\u00fcrgen \u20ac");

		String text = pc.write().unescaped().toText();
		expectThat(text).contains("name=J\u00fcrgen \u20ac");

		StringWriter sw = new StringWriter();
		pc.write().unescaped().to(sw);
		expectEqual(withoutTimestamp(text), withoutTimestamp(sw.toString()));
	}


	// removes all comment lines: with comment(...) the timestamp is the second line
	private static String withoutTimestamp(String s)
	{
		return s.replaceAll("(?m)^#.*\\R", "");
	}


	private static String withoutTimestamp(byte[] b)
	{
		return withoutTimestamp(new String(b, StandardCharsets.ISO_8859_1));
	}


	@Test
	public void testPropsConfigWithDefaults() throws Exception
	{
		Properties defaults = new Properties();
		defaults.setProperty("k","v");

		ConfigActual.of(new PropsConfig(new Properties(defaults)))
			.get("k", "v")
			.contains("k", true)
			.keys("k");
	}


	@Test
	public void testProxyConfig()
	{
		// increase coverage of ProxyConfig methods:
		// using TranslateConfig since it passes the tested methods
		ConfigActual.of(TranslateConfig.norm(new MapConfig()))
			.immutable(false)
			.clear()
			.get("a", null)
			.set("a", "1")
			.get("a", "1");
	}


	@Test
	public void testTranslateConfig()
	{
		ConfigActual.of(TranslateConfig.norm(new MapConfig(Map.of("a", "1 ", "b", " "))))
			.get("a", "1")
			.get("b", null)
			.get("c", null)
			.immutable(false)
			.contains("a", true)
			.contains("b", false)
			.keys("a")
			.toString("Config[translate->map]");
	}
}
