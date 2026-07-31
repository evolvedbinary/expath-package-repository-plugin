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

import com.evolvedbinary.j8fu.tuple.Tuple2;
import org.apache.maven.plugins.annotations.Parameter;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.evolvedbinary.j8fu.tuple.Tuple.Tuple;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNonEmpty;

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
        final List<Tuple2<String, String>> tuples = new ArrayList<>();
        if (isNonEmpty(getName())) {
            tuples.add(Tuple("name", getName()));
        }
        if (isNonEmpty(getAbbrev())) {
            tuples.add(Tuple("abbrev", getAbbrev()));
        }
        if (isNonEmpty(getVersion())) {
            tuples.add(Tuple("version", getVersion()));
        }
        if (isNonEmpty(getSemanticVersion())) {
            tuples.add(Tuple("semantic-version", getSemanticVersion()));
        }
        if (isNonEmpty(getSemanticVersionMin())) {
            tuples.add(Tuple("semantic-version-min", getSemanticVersionMin()));
        }
        if (isNonEmpty(getSemanticVersionMax())) {
            tuples.add(Tuple("semantic-version-max", getSemanticVersionMax()));
        }

        final StringBuilder buf = new StringBuilder();
        buf.append('{');
        for (int i = 0; i < tuples.size(); i++) {
            buf.append('"').append(tuples.get(i)._1).append('"').append(": ")
                    .append('"').append(tuples.get(i)._2).append('"');

            if (i < tuples.size() - 1) {
                buf.append(", ");
            }
        }
        buf.append('}');

        return buf.toString();
    }


}
