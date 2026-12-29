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


import java.util.concurrent.PriorityBlockingQueue;


/**
 * Private work queue. The sole producer is ThreadPoolExecutor.execute, via offer.
 * All entries have normal priority in a FIFO pool. No caller can bypass the
 * admission checks through put, add or direct access to the underlying executor.
 */
final class ScalingQueue extends PriorityBlockingQueue<Runnable>
{
	private static final long serialVersionUID = 1L;
	private final int capacity_;


	ScalingQueue(int capacity)
	{
		capacity_ = capacity;
	}


	@Override
	public boolean offer(Runnable command)
	{
		WorkItem item = (WorkItem)command;
		if (item.tryGrowth_)
			return false; // ask ThreadPoolExecutor to add a worker

		if (capacity_ == Integer.MAX_VALUE)
			return enqueue(item);

		// Serialize only bounded producers. Consumers can only free space.
		synchronized (this)
		{
			return size() < capacity_ && enqueue(item);
		}
	}


	private boolean enqueue(WorkItem item)
	{
		item.enqueued_ = super.offer(item);
		return item.enqueued_;
	}
}
