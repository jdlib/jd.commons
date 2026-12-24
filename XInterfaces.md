# Package jd.commons.util.function

contains counterparts of the functional interfaces in `java.util.function`
that can throw checked exceptions. All of these checked counterparts
have an additional type parameter to specify the type of thrown Exceptions:
	
	import java.io.*;
	import java.sql.*;
	import jd.commons.util.function.*;
	
	XFunction<File,InputStream,IOException> fopen = FileInputStream::new;
	XPredicate<ResultSet,SQLException> hasNext = ResultSet::next;
	XConsumer ...
	XSupplier ... 
	XRunnable ...
	XBiConsumer ...
	XBiFunction ... 
	XBiPredicate ...

Like their unchecked counterparts, you can combine or chain them.

Every checked instance can also be turned into its unchecked counterpart: Any checked exception is automatically turned into a RuntimeException using `jd.commons.util.function.UncheckedException.wrap(Exception)`:

	XFunction<File,InputStream,IOException> fopenChecked = FileInputStream::new;
	Function<File,InputStream> fopenUnchecked = XFunction.unchecked(fopenChecked);

