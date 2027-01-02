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


import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.stream.Stream;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.io.fluent.ByteReadFrom;
import jd.commons.io.fluent.ByteSource;
import jd.commons.io.fluent.ByteTarget;
import jd.commons.io.fluent.ByteWriteTo;
import jd.commons.io.fluent.CharReadFrom;
import jd.commons.io.fluent.CharSource;
import jd.commons.io.fluent.CharTarget;
import jd.commons.io.fluent.CharWriteTo;
import jd.commons.io.fluent.IOHandler;
import jd.commons.io.lib.OpenInputStream;


/**
 * A {@link Config} implementation based on a {@link Properties} object.
 * Properties can have a default properties that contains default values for any keys not
 * found in the primary Properties and PropsConfig reports keys and values from that
 * default properties if present. Remove and clear affect only the primary properties;
 * values from the defaults stay visible.
 * <p>
 * {@link #read()} and {@link #write()} support serialization of a PropsConfig using the Properties
 * serialization mechanism.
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
		return new PropsRead();
	}


	/**
	 * PropsRead allows you to define the source where to read the properties from.
	 * Char sources such as a Reader or a String are read directly.
	 * Byte source such as a file need a charset first, for example
	 * {@code read().asUtf8().from(path)}, or {@link #xml()} for an XML source
	 */
	public class PropsRead extends CharReadFrom<PropsConfig,IOException>
	{
		private PropsRead()
		{
			super(new LoadHandler());
		}


		/**
		 * Instructs the builder to read the properties from a XML.
		 * XML properties can only be read from byte sources.
		 * @return a new
		 * @see Properties#loadFromXML(InputStream)
		 */
		public ByteReadFrom<PropsConfig,IOException> xml()
		{
			return new ByteReadFrom<>(new LoadXmlHandler());
		}
	}


	private class LoadHandler extends IOHandler<CharSource,Reader,PropsConfig,IOException>
	{
		@Override
		public IOHandler<?,?,?,?> getInner()
		{
			return null;
		}

		@Override
		public PropsConfig runSupplier(CharSource source) throws IOException
		{
			try (Reader reader = source.getReader())
			{
				return runDirect(reader);
			}
		}

		@Override
		public PropsConfig runDirect(Reader reader) throws IOException
		{
			props_.load(reader);
			return PropsConfig.this;
		}
	}


	/**
	 * Loads XML Properties from a ByteSource using {@link Properties#loadFromXML(InputStream)}.
	 * Properties does not have a Reader based load mechanism of XML properties.
	 */
	private class LoadXmlHandler extends IOHandler<ByteSource,InputStream,PropsConfig,IOException>
	{
		@Override
		public IOHandler<?,?,?,?> getInner()
		{
			return null;
		}

		@Override
		public PropsConfig runSupplier(ByteSource source) throws IOException
		{
			try (InputStream in = source.getInputStream())
			{
				return runDirect(in);
			}
		}

		@Override
		public PropsConfig runDirect(InputStream in) throws IOException
		{
			props_.loadFromXML(OpenInputStream.wrap(in)); // loadFromXML closes the stream
			return PropsConfig.this;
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
	 * PropsWrite allows you to define the target where to write the properties to.
	 * Char targets such as a Writer can be written directly, Byte targets such as a file
	 * need a charset first, for example {@code write().asUtf8().to(file)}.
	 */
	public class PropsWrite extends CharWriteTo<Void,IOException>
	{
		private PropsWrite()
		{
			super(new StoreHandler());
		}

		private StoreHandler handler()
		{
			return (StoreHandler)handler_;
		}

		/**
		 * Instructs the builder to use the given comment.
		 * @param comment the comment, can be null
		 * @return this
		 */
		public PropsWrite comment(String comment)
		{
			handler().comment_ = comment;
			return this;
		}

		/**
		 * Writes characters outside ASCII as they are not as \\uXXXX escapes.
		 * Use it only with a charset that can encode every key and value, e.g. UTF-8.
		 * @return this
		 */
		public PropsWrite unescaped()
		{
			handler().escaped_ = false;
			return this;
		}

		/**
		 * Instructs the builder to write the properties in XML format using the given charset.
		 * XML properties can only be written to byte targets.
		 * @param charset the charset, not null
		 * @return a new builder to specify the target
		 * @see Properties#storeToXML(OutputStream, String)
		 */
		public ByteWriteTo<Void,IOException> xml(Charset charset)
		{
			Check.notNull(charset, "charset");
			return new ByteWriteTo<>(new StoreXmlHandler(handler().comment_, charset));
		}
	}


	private class StoreHandler extends IOHandler<CharTarget,Writer,Void,IOException>
	{
		private String comment_;
		private boolean escaped_ = true;

		@Override
		public IOHandler<?,?,?,?> getInner()
		{
			return null;
		}

		@Override
		public Void runSupplier(CharTarget target) throws IOException
		{
			Check.notNull(target, "target");
			try (Writer writer = target.getWriter())
			{
				return runDirect(writer);
			}
		}

		@Override
		public Void runDirect(Writer writer) throws IOException
		{
			if (escaped_)
			{
				// Properties.store(Writer) does not escape, only store(OutputStream does)
				// Its output is ASCII so Latin-1 decoding gives the same characters
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				props_.store(out, comment_);
				writer.write(out.toString(StandardCharsets.ISO_8859_1));
				writer.flush();
			}
			else

				props_.store(writer, comment_); // flushes the writer
			return null;
		}
	}


	/**
	 * Stores XML Properties to a ByteTarget using {@link Properties#storeToXML(OutputStream, String, Charset)}.
	 * Properties does not have a Writer based store mechanism form XML properties.
	 */
	private class StoreXmlHandler extends IOHandler<ByteTarget,OutputStream,Void,IOException>
	{
		private final String comment_;
		private final Charset charset_;

		public StoreXmlHandler(String comment, Charset charset)
		{
			comment_ = comment;
			charset_ = charset;
		}

		@Override
		public IOHandler<?,?,?,?> getInner()
		{
			return null;
		}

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
			props_.storeToXML(out, comment_, charset_); // flushes but does not close the stream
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
