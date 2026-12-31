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
package jd.commons.io;


import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Assumptions;


/**
 * Adds ACL entries which deny a permission to the owner of a path, and restores the ACLs.
 * Skips the test if the file system has no ACLs.
 */
final class DenyAcls implements Closeable
{
	private final Deque<Runnable> restore_ = new ArrayDeque<>();
	private final List<IOException> errors_ = new ArrayList<>();


	void deny(FilePath path, AclEntryPermission permission) throws IOException
	{
		AclFileAttributeView view = Files.getFileAttributeView(path.toNioPath(), AclFileAttributeView.class);
		Assumptions.assumeTrue(view != null, "the file system has no ACLs");
		UserPrincipal owner = Files.getOwner(path.toNioPath());
		List<AclEntry> original = view.getAcl();
		List<AclEntry> acl = new ArrayList<>(original);
		acl.add(0, AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(owner).setPermissions(permission).build());
		view.setAcl(acl);
		restore_.push(() -> {
			try
			{
				view.setAcl(original);
			}
			catch (IOException e)
			{
				errors_.add(e);
			}
		});
	}


	/**
	 * Restores the ACLs in reverse order.
	 */
	@Override
	public void close() throws IOException
	{
		while (!restore_.isEmpty())
			restore_.pop().run();
		if (!errors_.isEmpty())
			throw errors_.get(0);
	}
}
