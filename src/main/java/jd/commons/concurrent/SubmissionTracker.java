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
package jd.commons.concurrent;


import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;


/**
 * Count before asking the pool to grow. An idle worker may still be waking up
 * for work already in the queue, which getActiveCount() would miss.
 */
final class SubmissionTracker
{
	private final AtomicInteger outstanding_ = new AtomicInteger();
	private final AtomicLong rejected_ = new AtomicLong();
	private final AtomicLong sequence_ = new AtomicLong();


	long nextSequence()
	{
		return sequence_.getAndIncrement();
	}


	int register()
	{
		return outstanding_.incrementAndGet();
	}


	void release()
	{
		outstanding_.decrementAndGet();
	}


	void reject()
	{
		rejected_.incrementAndGet();
		release();
	}


	int outstanding()
	{
		return outstanding_.get();
	}


	long rejected()
	{
		return rejected_.get();
	}
}
