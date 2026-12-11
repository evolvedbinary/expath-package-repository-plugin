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

import org.apache.maven.plugins.annotations.Parameter;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNotNullOrEmpty;

public class Package {

    @Parameter(required = false)
    @Nullable private String name;

    @Parameter(required = false)
    @Nullable private String abbrev;

    @Parameter(required = false)
    @Nullable private String version;

    @Parameter(required = false)
    @Nullable private String semanticVersion;

    @Parameter(required = false)
    @Nullable private String semanticVersionMin;

    @Parameter(required = false)
    @Nullable private String semanticVersionMax;

    @Parameter(required = false)
    @Nullable private String setFileNamePropertyName;

    @Parameter(required = false)
    @Nullable private String setPathPropertyName;

    public @Nullable String getName() {
        return name;
    }

    public @Nullable String getAbbrev() {
        return abbrev;
    }

    public @Nullable String getVersion() {
        return version;
    }

    public @Nullable String getSemanticVersion() {
        return semanticVersion;
    }

    public @Nullable String getSemanticVersionMin() {
        return semanticVersionMin;
    }

    public @Nullable String getSemanticVersionMax() {
        return semanticVersionMax;
    }

    public @Nullable String getSetFileNamePropertyName() {
        return setFileNamePropertyName;
    }

    public @Nullable String getSetPathPropertyName() {
        return setPathPropertyName;
    }

    @Override
    public String toString() {

        final List<String> tuples = new ArrayList<>();
        if (isNotNullOrEmpty(getName())) {
            tuples.add("name");
            tuples.add(getName());
        }
        if (isNotNullOrEmpty(getAbbrev())) {
            tuples.add("abbrev");
            tuples.add(getAbbrev());
        }
        if (isNotNullOrEmpty(getVersion())) {
            tuples.add("version");
            tuples.add(getVersion());
        }
        if (isNotNullOrEmpty(getSemanticVersion())) {
            tuples.add("semantic-version");
            tuples.add(getSemanticVersion());
        }
        if (isNotNullOrEmpty(getSemanticVersionMin())) {
            tuples.add("semantic-version-min");
            tuples.add(getSemanticVersionMin());
        }
        if (isNotNullOrEmpty(getSemanticVersionMax())) {
            tuples.add("semantic-version-max");
            tuples.add(getSemanticVersionMax());
        }

        final StringBuilder buf = new StringBuilder();
        buf.append('{');
        for (int i = 0; i < tuples.size(); i++) {
            buf.append('"').append(tuples.get(i)).append('"').append(": ")
                    .append('"').append(tuples.get(++i)).append('"');

            if (i < tuples.size() - 1) {
                buf.append(", ");
            }
        }
        buf.append('}');

        return buf.toString();
    }
}
