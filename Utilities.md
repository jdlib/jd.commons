# Utilities

This page lists utility classes provided by package `jd.commons.util`.

## jd.commons.util.Utils

A classic collection of static utility methods:

	import jd.commons.util.Utils;
	
	String s = ... 
	s = Utils.cutStart(s, "/"); // removes a leading "/" from the String
	s = Utils.padEnd(s, 15, '.');
	s = Utils.startUpperCase(s);
	
## jd.commons.util.ClassLoad	

provides easy class loading:

	import jd.commons.util.ClassLoad;
	import org.example.Type;
	
	Class<?> cls = ClassLoad.forName("org.example.StringType").getOrNull();
	ClassLoader cl = ...;
	Class<? extends Type> cls2 = ClassLoad
		.forName("org.example.StringType")
		.using(cl)
		.derivedFrom(Type.class)
		.getOrThrow(IllegalStateException::new);


## jd.commons.util.Slice

a [slice operator](https://www.rfc-editor.org/rfc/rfc9535#name-array-slice-selector) for Java:

	import jd.commons.util.Slice;
	
	Slice slice = Slice.builder().start(5).end(1).step(-2).build();
	List<String> input = ...
	List<String> sliced = slice.applyTo(input);


## jd.commons.util.Arguments

processes command-line arguments passed to the `main` method:

	import jd.commons.util.Arguments;
	
	String[] args = ...
	Arguments arguments = new Arguments(args);
	boolean showHelp = arguments.consumeAny("-?", "-h", "--help");
	File inputFile = arguments.next("inputFile").notNull().asFile();
	
## jd.commons.util.Unbox

provides null-safe conversion methods from Number, Character and Boolean objects to primitive values.
Number conversions are narrowing primitive conversions (JLS 5.1.3).

	import jd.commons.util.Unbox;
	
	Number n  = ...
	double d1 = Unbox.toDouble(n);
	double d2 = Unbox.toDouble(n, 1.0);
	int i1    = Unbox.toInt(n);
	int i2    = Unbox.toInt(n, 5);
	
## jd.commons.util.Pair

an immutable pair of two value, for example to return two results from a method, or to carry
two values through a stream. Both elements may be null:

	import java.util.Map;
	import jd.commons.util.Pair;
	
	Pair<String,Integer> p = Pair.of("width", 120);
	String name = p.first();
	int value   = p.second();
	
	Pair<String,Integer> doubled = p.mapSecond(v -> v*2); // <width:240>
	Pair<Integer,String> swapped = p.swap();              // <120:width>
	Map.Entry<String,Integer> entry = p.toEntry(); // permits null, unlike Map.entry
	Pair<String,Integer> fromEntry = Pair.ofEntry(entry);
	Stream<String> both = Pair.stream(Pair.of("a", "b")); // "a", "b"
	double d2 = Unbox.toDouble(n, 1.0);
	int i1    = Unbox.toInt(n);
	int i2    = Unbox.toInt(n, 5);

