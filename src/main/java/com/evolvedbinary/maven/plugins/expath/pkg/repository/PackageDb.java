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

import org.apache.commons.io.input.CloseShieldInputStream;
import org.apache.commons.io.output.CountingOutputStream;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.stream.StreamResult;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.evolvedbinary.maven.plugins.expath.pkg.repository.PackageInfo.METADATA_FILE_EXTENSION;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNonEmpty;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.XmlUtils.DOCUMENT_BUILDER_FACTORY;

/**
 * Just a mapping from either {@link Package#abbrev} or {@link Package#name} to {@link PackageInfo#path}.
 *
 * Used by the {@link CacheManager}.
 */
class PackageDb {

    private static final String PACKAGE_DB_FILENAME = "packages.xml";

    public static List<PackageInfo> findPackageInfos(final Path dir, final PackageAbbrevAndOrName packageAbbrevAndOrName)
            throws IOException {
        final Path packageDb = dir.resolve(PACKAGE_DB_FILENAME);
        if (!Files.exists(packageDb)) {
            return Collections.emptyList();
        }

        try (final FileInputStream is = new FileInputStream(packageDb.toFile())) {
            final List<PackageInfo> packageInfos = new ArrayList<>();

            final FileLock lock = is.getChannel().lock(0L, Long.MAX_VALUE, true);
            try {
                withPackages(is, packageElem -> {

                    // does this match the name or abbrev
                    boolean matches = false;
                    if (packageAbbrevAndOrName.name != null) {
                        matches = packageAbbrevAndOrName.name.equals(packageElem.getAttribute("name"));
                    }
                    if (matches == false && packageAbbrevAndOrName.abbrev != null) {
                        matches = packageAbbrevAndOrName.abbrev.equals(packageElem.getAttribute("abbrev"));
                    }

                    if (matches) {
                        withPackageInfos(packageElem, packageInfoElem -> {
                            final String packageInfoElemPath = packageInfoElem.getAttribute("path");
                            final Path packageInfoFile = dir.resolve(packageInfoElemPath);
                            try (final InputStream pkgInfoIs = Files.newInputStream(packageInfoFile)) {
                                packageInfos.add(PackageInfo.deserialize(new InputSource(pkgInfoIs)));
                            } catch (final ParserConfigurationException | SAXException e) {
                                throw new IOException(e);
                            }
                        });
                    }
                });
            } catch (final ParserConfigurationException | SAXException e) {
                throw new IOException(e);
            } finally {
                // check an exception has not closed the channel
                if (lock.channel() != null && lock.channel().isOpen()) {
                    lock.close();
                }
            }

            return packageInfos;
        }
    }

    public static void addPackageInfo(final Path dir, final PackageAbbrevAndOrName abbrevName,
            final PackageInfo pkgInfo) throws IOException {
        final Path packageDb = dir.resolve(PACKAGE_DB_FILENAME);

        try (final RandomAccessFile randomAccessFile = new RandomAccessFile(packageDb.toFile(), "rw")) {
            final FileLock lock = randomAccessFile.getChannel().lock();
            try {

                // read into memory the current state of the database from disk
                final Map<PackageAbbrevOrName, Set<String>> db;
                if (randomAccessFile.length() > 0) {
                    // NOTE: no need to close as opened on file descriptor, we also shield against loadDb closing the stream
                    final InputStream is = new CloseShieldInputStream(new FileInputStream(randomAccessFile.getFD()));
                    db = loadDb(is);
                } else {
                    // new db
                    db = new LinkedHashMap<>();
                }

                /* we de-normalise the abbrev and name into two separate entries in the db */

                // add the new packageInfo to the database for the abbrev
                if (abbrevName.abbrev != null) {
                    addToDb(db, PackageAbbrevOrName.abbrev(abbrevName.abbrev), pkgInfo);
                }

                // add the new packageInfo to the database for the name
                if (abbrevName.name != null) {
                    addToDb(db, PackageAbbrevOrName.name(abbrevName.name), pkgInfo);
                }

                // write out the new database to disk
                randomAccessFile.seek(0);

                // NOTE: no need to close as opened on file descriptor
                final CountingOutputStream os = new CountingOutputStream(new FileOutputStream(randomAccessFile.getFD()));
                saveDb(db, os);

                // truncate any remaining bytes
                randomAccessFile.setLength(os.getByteCount());

            } finally {
                // check an exception has not closed the channel
                if (lock.channel() != null && lock.channel().isOpen()) {
                    lock.close();
                }
            }
        } catch (final ParserConfigurationException | SAXException | TransformerException e) {
            throw new IOException(e);
        }
    }

    private static void addToDb(final Map<PackageAbbrevOrName, Set<String>> db,
            final PackageAbbrevOrName key, final PackageInfo pkgInfo) {
        Set<String> currentEntry = db.get(key);
        if (currentEntry == null) {
            currentEntry = new LinkedHashSet<>();
            db.put(key, currentEntry);
        }
        currentEntry.add(pkgInfo.getPath() + METADATA_FILE_EXTENSION);
    }

    private static void saveDb(final Map<PackageAbbrevOrName, Set<String>> db, final OutputStream os)
            throws ParserConfigurationException, TransformerException {
        final DocumentBuilder documentBuilder = DOCUMENT_BUILDER_FACTORY.newDocumentBuilder();
        final Document document = documentBuilder.newDocument();
        final Element packagesElem = document.createElement("packages");

        for (final Map.Entry<PackageAbbrevOrName, Set<String>> entries : db.entrySet()) {
            final Element packageElem = document.createElement("package");

            if (entries.getKey().isAbbrev()) {
                packageElem.setAttribute("abbrev", entries.getKey().get());
            } else {
                packageElem.setAttribute("name", entries.getKey().get());
            }

            for (final String packageInfoPath : entries.getValue()) {
                final Element packageInfo = document.createElement("packageInfo");
                packageInfo.setAttribute("path", packageInfoPath);
                packageElem.appendChild(packageInfo);
            }
            packagesElem.appendChild(packageElem);
        }
        document.appendChild(packagesElem);

        XmlUtils.serialize(document, new StreamResult(os));
    }

    private static Map<PackageAbbrevOrName, Set<String>> loadDb(final InputStream is)
            throws IOException, SAXException, ParserConfigurationException {
        final Map<PackageAbbrevOrName, Set<String>> db = new LinkedHashMap<>();
        withPackages(is, packageElem -> {
            final Set<String> packageInfoPaths = new LinkedHashSet<>();
            withPackageInfos(packageElem, packageInfoElem -> {
                final String path = packageInfoElem.getAttribute("path");
                packageInfoPaths.add(path);
            });

            final PackageAbbrevOrName packageAbbrevOrName;
            final String abbrev = packageElem.getAttribute("abbrev");
            if (isNonEmpty(abbrev)) {
                packageAbbrevOrName = PackageAbbrevOrName.abbrev(abbrev);
            } else {
                packageAbbrevOrName = PackageAbbrevOrName.name(packageElem.getAttribute("name"));
            }

            db.put(packageAbbrevOrName, packageInfoPaths);
        });
        return db;
    }

    private static void withPackages(final InputStream is, final PackageInfoConsumer packageConsumer)
            throws ParserConfigurationException, IOException, SAXException {
        final DocumentBuilder documentBuilder = DOCUMENT_BUILDER_FACTORY.newDocumentBuilder();
        final Document document = documentBuilder.parse(is);
        final Element root = document.getDocumentElement();
        final NodeList packageElems = root.getElementsByTagName("package");
        for (int i = 0; i < packageElems.getLength(); i++) {
            final Element packageElem = (Element) packageElems.item(i);
            packageConsumer.accept(packageElem);
        }
    }

    private static void withPackageInfos(final Element packageElem,
            final PackageInfoConsumer packageInfoConsumer) throws IOException {
        final NodeList packageInfoElems = packageElem.getElementsByTagName("packageInfo");
        for (int i = 0; i < packageInfoElems.getLength(); i++) {
            final Element packageInfoElem = (Element) packageInfoElems.item(i);
            packageInfoConsumer.accept(packageInfoElem);
        }
    }

    @FunctionalInterface
    private interface PackageInfoConsumer {
        void accept(final Element packageInfoElement) throws IOException;
    }
}
