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


import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.stream.Stream;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.io.fluent.AsCharset;
import jd.commons.io.fluent.ByteReadFrom;
import jd.commons.io.fluent.ByteSource;
import jd.commons.io.fluent.ByteTarget;
import jd.commons.io.fluent.ByteWriteTo;
import jd.commons.io.fluent.IOHandler;
import jd.commons.io.lib.OpenInputStream;
import jd.commons.io.lib.OpenOutputStream;


/**
 * A Config implementation based on a {@link Properties} object.
 * Properties can have a default properties that contains default values for any keys not
 * found in the primary Properties and PropsConfig reports keys and values from that
 * default properties if present. Remove and clear affect only the primary properties;
 * values from the defaults stay visible.
 * <p>
 * {@link #read()} and {@link #write()} support serialization of a PropsConfig using the Properties
 * serialization mechanism. Default charset is ISO-8859-1 but can be overriden via {@link PropsRead#as(Charset)}
 * or PropsWrite
 */
public class PropsConfig extends Config
{
	private final Properties props_;


	/**
	 * @return a PropsConfig backed by System properties
	 * @see System#getProperties()
	 */
	public static PropsConfig system()
	{
		return new PropsConfig(System.getProperties());
	}


	/**
	 * Creates a new PropsConfig for a new Properties object.
	 */
	public PropsConfig()
	{
		this(null);
	}


	/**
	 * Creates a Config object based on the given properties.
	 * @param properties a properties object. If null, a new properties object is created.
	 */
	public PropsConfig(Properties properties)
	{
		props_ = properties != null ? properties : new Properties();
	}


	/**
	 * @return the underlying Properties.
	 */
	public Properties getProperties()
	{
		return props_;
	}


	/**
	 * Returns an Input builder object to specify the source
	 * which should be read in order to fill this PropConfig.
	 * @return the builder
	 */
	@CheckReturnValue
	public static PropsRead readProps()
	{
		return new PropsConfig().read();
	}


	/**
	 * @return a PropsReader builder to specify how and from what source to read the Properties.
	 */
	@CheckReturnValue
	public PropsRead read()
	{
		return new PropsRead(new PropReadHandler());
	}


	/**
	 * PropsRead allows you to define the source where to read the properties from.
	 */
	public static class PropsRead extends ByteReadFrom<PropsConfig,IOException> implements AsCharset<PropsRead>
	{
		private PropsRead(PropReadHandler handler)
		{
			super(handler);
		}

		private PropReadHandler propReadHandler()
		{
			return (PropReadHandler)handler_;
		}

		/**
		 * Instructs the builder to read an XML source.
		 * @return this
		 */
		public PropsRead xml()
		{
			propReadHandler().xml_ = true;
			return this;
		}


		/**
		 * Specifies the charset that is used to load the properties.
		 * By default this equals ISO-8859-1.
		 * @param charset a Charset, not null
		 */
		@Override
		public PropsRead as(Charset charset)
		{
			propReadHandler().charset_ = Check.notNull(charset, "charset");
			return this;
		}
	}


	private class PropReadHandler extends IOHandler<ByteSource,InputStream,PropsConfig,IOException>
	{
		private boolean xml_;
		private Charset charset_;

		@Override
		public PropsConfig runSupplier(ByteSource source) throws IOException
		{
			checkValid();
			try (InputStream in = source.getInputStream())
			{
				return runDirect(in);
			}
		}

		@Override
		public PropsConfig runDirect(InputStream in) throws IOException
		{
			checkValid();
			if (xml_)
				props_.loadFromXML(OpenInputStream.wrap(in)); // loadFromXML closes the stream
			else if (charset_ == null)
				props_.load(in);
			else
			{
				try (InputStreamReader reader = new InputStreamReader(OpenInputStream.wrap(in), charset_))
				{
					props_.load(reader);
				}
			}
			return PropsConfig.this;
		}


		private void checkValid()
		{
			if (xml_ && charset_ != null)
				throw new IllegalStateException("can't combine xml loading with a charset");
		}
	}


	/**
	 * @return a PropsWriter builder to specify how and where to write the Properties to.
	 */
	@CheckReturnValue
	public PropsWrite write()
	{
		return new PropsWrite();
	}


	/**
	 * PropsWrite allows you to define the target where to write the properties
	 */
	public class PropsWrite extends ByteWriteTo<Void,IOException> implements AsCharset<PropsWrite>
	{
		private PropsWrite()
		{
			super(new PropWriteHandler());
		}


		private PropWriteHandler handler()
		{
			return (PropWriteHandler)handler_;
		}


		/**
		 * Instructs the builder to use the given comment.
		 * @return this
		 */
		public PropsWrite comment(String comment)
		{
			handler().comment_ = comment;
			return this;
		}


		/**
		 * Instructs the builder to write as XML.
		 * By default the charset used is UTF-8
		 * @return this
		 * @see Properties#storeToXML(OutputStream, String)
		 */
		public PropsWrite xml()
		{
			handler().xml_ = true;
			return this;
		}


		/**
		 * Specifies the charset that is used to write the properties.
		 * By default this equals ISO-8859-1.
		 * @param charset a Charset, not null
		 */
		@Override
		public PropsWrite as(Charset charset)
		{
			handler().charset_ = Check.notNull(charset, "charset");
			return this;
		}
	}


	private class PropWriteHandler extends IOHandler<ByteTarget,OutputStream,Void,IOException>
	{
		private String comment_;
		private Charset charset_;
		private boolean xml_;

		@Override
		public Void runSupplier(ByteTarget target) throws IOException
		{
			Check.notNull(target, "target");
			try (OutputStream out = target.getOutputStream())
			{
				return runDirect(out);
			}
		}

		@Override
		public Void runDirect(OutputStream out) throws IOException
		{
			if (xml_)
				props_.storeToXML(out, comment_, charset_ != null ? charset_ : StandardCharsets.UTF_8);
			else if (charset_ == null)
				props_.store(out, comment_);
			else
			{
				try (OutputStreamWriter writer = new OutputStreamWriter(OpenOutputStream.wrap(out), charset_))
				{
					props_.store(writer, comment_);
				}
			}

			return null;
		}
	}


	/**
	 * {@inheritDoc}
	 */
	@Override protected String getInternal(String key)
	{
		return props_.getProperty(key);
	}


	/**
	 * {@inheritDoc}
	 */
	@Override protected void setInternal(String key, String value)
	{
		if (value == null)
			props_.remove(key);
		else
			props_.setProperty(key, value);
	}


	/**
	 * {@inheritDoc}
	 */
	@Override public Stream<String> keys()
	{
		return props_.stringPropertyNames().stream();
	}


	/**
	 * Returns false.
	 */
	@Override
	public boolean isImmutable()
	{
		return false;
	}


	/**
	 * {@inheritDoc}
	 */
	@Override
	public Config clear()
	{
		props_.clear();
		return this;
	}


	/**
	 * {@inheritDoc}
	 */
	@Override
	protected void describe(StringBuilder s)
	{
		s.append("props");
	}
}
