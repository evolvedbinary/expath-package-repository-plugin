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

import java.util.Objects;

class PackageAbbrevOrName {
    private final String abbrevOrName;
    private final boolean isAbbrev;

    private PackageAbbrevOrName(final String abbrevOrName, final boolean isAbbrev) {
        this.abbrevOrName = abbrevOrName;
        this.isAbbrev = isAbbrev;
    }

    static PackageAbbrevOrName abbrev(final String abbrev) {
        return new PackageAbbrevOrName(abbrev, true);
    }

    static PackageAbbrevOrName name(final String name) {
        return new PackageAbbrevOrName(name, false);
    }

    public String get() {
        return abbrevOrName;
    }

    public boolean isAbbrev() {
        return isAbbrev;
    }

    @Override
    public boolean equals(final Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        final PackageAbbrevOrName other = (PackageAbbrevOrName) o;
        return isAbbrev == other.isAbbrev && Objects.equals(abbrevOrName, other.abbrevOrName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(abbrevOrName, isAbbrev);
    }
}
