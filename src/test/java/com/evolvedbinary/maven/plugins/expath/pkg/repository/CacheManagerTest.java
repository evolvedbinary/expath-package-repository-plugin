/*
 * EXPath Package Repository Maven Plugin
 * Copyright (C) 2024, Evolved Binary Ltd
 *
 * admin@evolvedbinary.com
 * https://www.evolvedbinary.com
 *
 * SPDX-License-Identifier: BUSL-1.1
 *
 * Use of this software is governed by the Business Source License 1.1
 * included in the LICENSE file and at www.mariadb.com/bsl11.
 *
 * Change Date: 2029-07-31
 *
 * On the date above, in accordance with the Business Source License, use
 * of this software will be governed by the Apache License, Version 2.0.
 *
 * Additional Use Grant: Production use of the Licensed Work for a permitted
 * purpose. A Permitted Purpose is any purpose other than a Competing Use.
 * A Competing Use means making the Software available to others in a commercial
 * product or service that: substitutes for the Software; substitutes for any
 * other product or service we offer using the Software that exists as of the
 * date we make the Software available; or offers the same or substantially
 * similar functionality as the Software.
 */
package com.evolvedbinary.maven.plugins.expath.pkg.repository;

import org.junit.Test;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.Optional;

import static org.junit.Assert.assertEquals;

public class CacheManagerTest {

    @Test
    public void getAbbrevAndOrName() throws NoSuchFieldException, IllegalAccessException {
        Package pkg = createPackage(null, null);
        PackageDb.AbbrevAndOrName abbrevAndOrName = CacheManager.getAbbrevAndOrName(pkg);
        assertEquals(Optional.empty(), abbrevAndOrName.getName());
        assertEquals(Optional.empty(), abbrevAndOrName.getAbbrev());

        final String name = "my-name";

        pkg = createPackage(name, null);
        abbrevAndOrName = CacheManager.getAbbrevAndOrName(pkg);
        assertEquals(Optional.of(name), abbrevAndOrName.getName());
        assertEquals(Optional.empty(), abbrevAndOrName.getAbbrev());

        final String abbrev = "my-abbrev";

        pkg = createPackage(null, abbrev);
        abbrevAndOrName = CacheManager.getAbbrevAndOrName(pkg);
        assertEquals(Optional.empty(), abbrevAndOrName.getName());
        assertEquals(Optional.of(abbrev), abbrevAndOrName.getAbbrev());

        pkg = createPackage(name, abbrev);
        abbrevAndOrName = CacheManager.getAbbrevAndOrName(pkg);
        assertEquals(Optional.of(name), abbrevAndOrName.getName());
        assertEquals(Optional.of(abbrev), abbrevAndOrName.getAbbrev());
    }

    @SuppressWarnings("unchecked")
    private static Package createPackage(@Nullable final String name, @Nullable final String abbrev) throws NoSuchFieldException, IllegalAccessException {
        final Package pkg = new Package();
        final Class<Package> pkgClass = (Class<Package>) pkg.getClass();
        final Field fldName = pkgClass.getDeclaredField("name");
        final Field fldAbbrev = pkgClass.getDeclaredField("abbrev");

        fldName.setAccessible(true);
        fldName.set(pkg, name);
        fldAbbrev.setAccessible(true);
        fldAbbrev.set(pkg, abbrev);

        return pkg;
    }
}
