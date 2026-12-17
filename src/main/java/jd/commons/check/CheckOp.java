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
 * Copyright 2025 the original author or authors.
 */
package jd.commons.check;


enum CheckOp
{
	GREATER
	{
		@Override
		public String symbol()
		{
			return ">";
		}

		@Override
		public boolean compare(double v1, double v2)
		{
			return v1 > v2;
		}

		@Override
		public boolean compare(long v1, long v2)
		{
			return v1 > v2;
		}
	},
	GREATER_EQ
	{
		@Override
		public String symbol()
		{
			return ">=";
		}

		@Override
		public boolean compare(double v1, double v2)
		{
			return v1 >= v2;
		}

		@Override
		public boolean compare(long v1, long v2)
		{
			return v1 >= v2;
		}
	},
	LESS
	{
		@Override
		public String symbol()
		{
			return "<";
		}

		@Override
		public boolean compare(double v1, double v2)
		{
			return v1 < v2;
		}

		@Override
		public boolean compare(long v1, long v2)
		{
			return v1 < v2;
		}
	},
	LESS_EQ
	{
		@Override
		public String symbol()
		{
			return "<=";
		}

		@Override
		public boolean compare(double v1, double v2)
		{
			return v1 <= v2;
		}

		@Override
		public boolean compare(long v1, long v2)
		{
			return v1 <= v2;
		}
	},
	EQ
	{
		@Override
		public String symbol()
		{
			return "==";
		}

		@Override
		public boolean compare(double v1, double v2)
		{
			return v1 == v2;
		}

		@Override
		public boolean compare(long v1, long v2)
		{
			return v1 == v2;
		}
	},
	NOT_EQ
	{
		@Override
		public String symbol()
		{
			return "!=";
		}

		@Override
		public boolean compare(double v1, double v2)
		{
			return v1 != v2;
		}

		@Override
		public boolean compare(long v1, long v2)
		{
			return v1 != v2;
		}
	};


	public abstract String symbol();


	public abstract boolean compare(double v1, double v2);


	public abstract boolean compare(long v1, long v2);
}
