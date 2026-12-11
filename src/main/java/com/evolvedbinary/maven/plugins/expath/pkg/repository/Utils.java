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

import javax.annotation.Nullable;

class Utils {

    /**
     * Return true if the string is null or empty.
     *
     * @param s the string to test.
     *
     * @return true if the string is null or empty, false otherwise.
     */
    public static boolean isNullOrEmpty(@Nullable final String s) {
        return s == null || s.isEmpty();
    }

    /**
     * Return true if the string is not null and is not empty.
     *
     * @param s the string to test.
     *
     * @return true if the string is not null and is not empty, false otherwise.
     */
    public static boolean isNotNullOrEmpty(@Nullable final String s) {
        return s != null && !s.isEmpty();
    }

    /**
     * Return true if the string is not empty.
     *
     * @param s the string to test.
     *
     * @return true if the string is not empty, false otherwise.
     */
    public static boolean isNonEmpty(final String s) {
        return !s.isEmpty();
    }

    /**
     * Returns the input String if it is not null, and is not empty,
     * otherwise returns null;
     *
     * @param s the string to test.
     *
     * @return the String if it is not null, and is not empty, otherwise null.
     */
    public static @Nullable String nullIfEmpty(@Nullable final String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        return s;
    }
}
