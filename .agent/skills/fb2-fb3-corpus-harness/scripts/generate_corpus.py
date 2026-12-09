#!/usr/bin/env python3
"""
Deterministic FB2 (.fb2, .fb2.zip, .fbz), FB3 (.fb3) & EPUB (.epub) edge-case fixture generator for Folio.
Zero external dependencies (uses Python stdlib only).
"""

import argparse
import base64
import hashlib
import json
import os
import subprocess
import struct
import sys
import time
import zipfile
import zlib
from pathlib import Path


def make_png(width: int, height: int, rgb_top: tuple[int, int, int], rgb_bottom: tuple[int, int, int]) -> bytes:
    """Generates a valid minimal RGB PNG image (cover or inline figure) using stdlib zlib."""
    raw_rows = bytearray()
    for y in range(height):
        raw_rows.append(0)  # Filter type 0 (None)
        t = y / max(height - 1, 1)
        r = int(rgb_top[0] * (1 - t) + rgb_bottom[0] * t)
        g = int(rgb_top[1] * (1 - t) + rgb_bottom[1] * t)
        b = int(rgb_top[2] * (1 - t) + rgb_bottom[2] * t)
        # Add simple geometric inner border for visual verification
        for x in range(width):
            if 6 <= x <= width - 7 and 6 <= y <= height - 7 and (x in (6, width - 7) or y in (6, height - 7)):
                raw_rows.extend((255, 85, 0))  # #FF5500 accent border
            else:
                raw_rows.extend((r, g, b))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=9)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")


def build_01_clean_utf8_rich(cover_b64: str, fig_b64: str) -> bytes:
    xml = f"""<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
  <description>
    <title-info>
      <genre>sf_cyberpunk</genre>
      <genre>prose_contemporary</genre>
      <author>
        <first-name>Elena</first-name>
        <middle-name>Viktorovna</middle-name>
        <last-name>Morozova</last-name>
      </author>
      <author>
        <first-name>Marcus</first-name>
        <last-name>Vance</last-name>
      </author>
      <book-title>Architects of Silent Paper</book-title>
      <annotation>
        <p>A comprehensive UTF-8 FictionBook 2.0 reference volume testing multi-author metadata, nested chapters, epigraphs, poetry, tables, inline typography, images, and linked footnotes.</p>
      </annotation>
      <keywords>offline, typography, pagination, cyberpunk</keywords>
      <date value="2025-04-12">2025</date>
      <coverpage><image l:href="#cover.png"/></coverpage>
      <lang>en</lang>
      <src-lang>ru</src-lang>
      <translator>
        <first-name>Arthur</first-name>
        <last-name>Pendleton</last-name>
      </translator>
      <sequence name="The Folio Chronicles" number="1"/>
    </title-info>
    <publish-info>
      <book-name>Architects of Silent Paper</book-name>
      <publisher>Northern Meridian Press</publisher>
      <city>Tallinn</city>
      <year>2025</year>
      <isbn>978-9916-0-0001-4</isbn>
    </publish-info>
    <document-info>
      <id>folio-fixture-01-utf8-rich</id>
      <version>1.2</version>
    </document-info>
  </description>
  <body>
    <title><p>Architects of Silent Paper</p></title>
    <epigraph>
      <p>Paper remembers even when the network forgets.</p>
      <text-author>Old Archivist Proverb</text-author>
    </epigraph>
    <section id="part1">
      <title><p>Part I. Foundations of Ink</p></title>
      <section id="ch1">
        <title><p>Chapter 1. The Quiet Margin</p></title>
        <p>In the winter of twenty-forty, every library rediscovered the beauty of <strong>local-first</strong> books, <em>deterministic</em> pagination, <strikethrough>cloud lock-in</strikethrough>, inline <code>StaticLayout</code> metrics, H<sub>2</sub>O chemistry, and E=mc<sup>2</sup> superscripts<a l:href="#fn1" type="note">[1]</a>.</p>
        <p>Long paragraphs exercise line breaking, inter-word justification, and English hyphenation across narrow and wide viewports without losing a single character at page boundaries. Extraordinary electroencephalographic instrumentation requires uncompromisingly accurate hyphenation.</p>
        <subtitle>Verse Fragment</subtitle>
        <poem>
          <stanza>
            <v>Turn the leaf without a sound,</v>
            <v>Where sepia light and ink are bound.</v>
          </stanza>
          <stanza>
            <v>No distant server tracks the line,</v>
            <v>Every margin yours and mine.</v>
          </stanza>
        </poem>
        <cite>
          <p>A reader who owns the file owns the silence around it.</p>
          <text-author>M. Vance, Notebooks</text-author>
        </cite>
      </section>
      <section id="ch2">
        <title><p>Chapter 2. Measurements and Figures</p></title>
        <p>Below is an inline diagram followed by a structured comparison table<a l:href="#fn2" type="note">[2]</a>.</p>
        <image l:href="#figure1.png" title="Figure 1. Optical Margin Grid"/>
        <table>
          <tr><th>Theme</th><th>Canvas</th><th>Text</th></tr>
          <tr><td>Light</td><td>#FFFFFF</td><td>#000000</td></tr>
          <tr><td>Sepia</td><td>#F9F2E2</td><td>#000000</td></tr>
          <tr><td>Dark</td><td>#000000</td><td>#C4C4C6</td></tr>
        </table>
      </section>
    </section>
  </body>
  <body name="notes">
    <title><p>Notes</p></title>
    <section id="fn1">
      <title><p>1</p></title>
      <p>First footnote verifying inline bottom-sheet preview without losing reading position.</p>
    </section>
    <section id="fn2">
      <title><p>2</p></title>
      <p>Second footnote referencing optical margin proportions in traditional bookbinding.</p>
    </section>
  </body>
  <binary id="cover.png" content-type="image/png">{cover_b64}</binary>
  <binary id="figure1.png" content-type="image/png">{fig_b64}</binary>
</FictionBook>
"""
    return xml.encode("utf-8")


def build_02_win1251_cyrillic(cover_b64: str) -> bytes:
    xml = f"""<?xml version="1.0" encoding="windows-1251"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
  <description>
    <title-info>
      <genre>prose_classic</genre>
      <author>
        <first-name>Алексей</first-name>
        <middle-name>Николаевич</middle-name>
        <last-name>Соколов</last-name>
      </author>
      <book-title>Тишина бумажного переплета</book-title>
      <annotation>
        <p>Тестовая книга в кодировке Windows-1251 для проверки кириллических переносов, кавычек-«елочек» и сносок.</p>
      </annotation>
      <date value="2024">2024</date>
      <coverpage><image l:href="#cover.png"/></coverpage>
      <lang>ru</lang>
      <sequence name="Библиотека Фолио" number="1"/>
    </title-info>
    <document-info>
      <id>folio-fixture-02-win1251</id>
    </document-info>
  </description>
  <body>
    <section id="ru_ch1">
      <title><p>Глава 1. Бескомпромиссная типографика</p></title>
      <p>Высококвалифицированный типограф рассматривал рентгеноэлектрокардиографический оттиск и говорил: «Настоящая читалка обязана безупречно расставлять русские переносы и выравнивать строки по ширине без рек белых пробелов»<a l:href="#ru_fn1" type="note">[1]</a>.</p>
      <empty-line/>
      <p>Второй абзац после пустой строки проверяет отступ первой строки и корректность сохранения позиции при изменении кегля шрифта от двенадцати до тридцати шести пунктов.</p>
    </section>
    <section id="ru_ch2">
      <title><p>Глава 2. Вечерняя лампа</p></title>
      <p>Мягкий оттенок сепии снижает утомляемость глаз при длительном чтении в сумерках — особенно на экранах с высокой плотностью пикселей.</p>
    </section>
  </body>
  <body name="notes">
    <section id="ru_fn1">
      <title><p>1</p></title>
      <p>Примечание редактора: проверка отображения русской сноски во всплывающей нижней панели.</p>
    </section>
  </body>
  <binary id="cover.png" content-type="image/png">{cover_b64}</binary>
</FictionBook>
"""
    return xml.encode("cp1251")


def build_03_misdeclared_entities() -> bytes:
    # Intentionally declares UTF-8 while encoded in Windows-1251 AND includes unescaped & + HTML named entities!
    xml = """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
  <description>
    <title-info>
      <genre>sf_history</genre>
      <author>
        <first-name>Дмитрий</first-name>
        <last-name>Крылов</last-name>
      </author>
      <book-title>Архив R&D &amp; Co.</book-title>
      <annotation>
        <p>Проверка устойчивости парсера к неверно указанной кодировке и HTML-сущностям&nbsp;&mdash; &laquo;живой архив&raquo;.</p>
      </annotation>
      <lang>ru</lang>
    </title-info>
    <document-info>
      <id>folio-fixture-03-misdeclared</id>
    </document-info>
  </description>
  <body>
    <section id="m1">
      <title><p>Запись 1. Лаборатория R&D & Co.</p></title>
      <p>В старых домашних коллекциях встречаются файлы, где в заголовке написано UTF-8, но байты сохранены в Windows-1251, а внутри текста попадаются символы AT&T, R&D&nbsp;&mdash; и кавычки &laquo;без объявления сущностей&raquo;&hellip;</p>
    </section>
  </body>
</FictionBook>
"""
    return xml.encode("cp1251")


def build_06_standard_opc_fb3(cover_png: bytes, fig_png: bytes) -> bytes:
    buf_path = BytesIO()
    content_types = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/fb3/description.xml" ContentType="application/fb3-description+xml"/>
  <Override PartName="/fb3/body.xml" ContentType="application/fb3-body+xml"/>
</Types>"""
    root_rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdBook" Type="http://www.fictionbook.org/FictionBook3/relationships/Book" Target="fb3/description.xml"/>
  <Relationship Id="rIdThumb" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/thumbnail" Target="fb3/img/cover.png"/>
</Relationships>"""
    desc_rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdBody" Type="http://www.fictionbook.org/FictionBook3/relationships/body" Target="body.xml"/>
</Relationships>"""
    body_rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdImg1" Type="http://www.fictionbook.org/FictionBook3/relationships/image" Target="img/diagram.png"/>
</Relationships>"""
    description = """<?xml version="1.0" encoding="UTF-8"?>
<fb3-description xmlns="http://www.fictionbook.org/FictionBook3/description" id="f3-0001-standard" version="1.0">
  <title>
    <main>The Open Packaging Handbook</main>
    <sub>Native FB3 Architecture</sub>
  </title>
  <fb3-relations>
    <subject link="author" id="auth1">
      <title><main>Clara Lindqvist</main></title>
      <first-name>Clara</first-name>
      <last-name>Lindqvist</last-name>
    </subject>
  </fb3-relations>
  <fb3-classification>
    <subject>comp_programming</subject>
  </fb3-classification>
  <sequence title="The Folio Chronicles" number="2"/>
  <lang>en</lang>
  <written lang="en" date="2026-01-15">2026</written>
  <annotation>
    <p>Standard FictionBook 3.0 OPC container verifying description relationships, ordered/unordered lists, tables, inline images, and notebodies.</p>
  </annotation>
  <publisher>Northern Meridian Press</publisher>
  <isbn>978-9916-0-0002-1</isbn>
</fb3-description>"""
    body = """<?xml version="1.0" encoding="UTF-8"?>
<fb3-body xmlns="http://www.fictionbook.org/FictionBook3/body">
  <section id="fb3_sec1">
    <title><p>Chapter 1. Inside the OPC Container</p></title>
    <epigraph><p>Clean relationships make resilient books.</p></epigraph>
    <p>FictionBook 3 packages structured XML parts and raw binary images inside a standard ZIP container without Base64 inflation<note href="#fb3_fn1">[1]</note>.</p>
    <ul>
      <li>Zero Base64 decoding overhead</li>
      <li>Explicit MIME types in Content_Types</li>
      <li>Native ordered and unordered lists</li>
    </ul>
    <ol>
      <li>Read root relationships</li>
      <li>Parse description metadata</li>
      <li>Stream body sections</li>
    </ol>
    <p><img src="rIdImg1"/></p>
  </section>
  <section id="fb3_sec2">
    <title><p>Chapter 2. Pagination Fidelity</p></title>
    <p>Reflowing across portrait and two-column landscape layouts preserves exact block and character offsets.</p>
  </section>
  <notebody id="fb3_fn1">
    <title><p>1</p></title>
    <p>FB3 inline notebody target verified via relationship-aware DOM builder.</p>
  </notebody>
</fb3-body>"""

    with zipfile.ZipFile(buf_path, "w", compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml", content_types)
        z.writestr("_rels/.rels", root_rels)
        z.writestr("fb3/description.xml", description)
        z.writestr("fb3/_rels/description.xml.rels", desc_rels)
        z.writestr("fb3/body.xml", body)
        z.writestr("fb3/_rels/body.xml.rels", body_rels)
        z.writestr("fb3/img/cover.png", cover_png)
        z.writestr("fb3/img/diagram.png", fig_png)
    return buf_path.getvalue()


def build_07_relative_rels_ru_fb3(cover_png: bytes) -> bytes:
    buf_path = BytesIO()
    content_types = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/fb3/meta/description.xml" ContentType="application/fb3-description+xml"/>
  <Override PartName="/fb3/text/body.xml" ContentType="application/fb3-body+xml"/>
</Types>"""
    # Leading slash and nested subdirectories + ../ relative traversal!
    root_rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://www.fictionbook.org/FictionBook3/relationships/Book" Target="/fb3/meta/description.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/thumbnail" Target="/assets/cover.png"/>
</Relationships>"""
    desc_rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdBody" Type="http://www.fictionbook.org/FictionBook3/relationships/body" Target="../text/body.xml"/>
</Relationships>"""
    body_rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rCoverRef" Type="http://www.fictionbook.org/FictionBook3/relationships/image" Target="../../assets/cover.png"/>
</Relationships>"""
    description = """<?xml version="1.0" encoding="UTF-8"?>
<fb3-description xmlns="http://www.fictionbook.org/FictionBook3/description" id="f3-0002-ru-rels" version="1.0">
  <title>
    <main>Геометрия страницы</main>
  </title>
  <fb3-relations>
    <subject link="author" id="a1">
      <title><main>Ирина Белова</main></title>
      <first-name>Ирина</first-name>
      <last-name>Белова</last-name>
    </subject>
  </fb3-relations>
  <sequence title="Библиотека Фолио" number="2"/>
  <lang>ru</lang>
  <written lang="ru" date="2025-11-01">2025</written>
  <annotation>
    <p>Проверка относительных путей ../ в связях OPC и кириллической вёрстки формата FB3.</p>
  </annotation>
</fb3-description>"""
    body = """<?xml version="1.0" encoding="UTF-8"?>
<fb3-body xmlns="http://www.fictionbook.org/FictionBook3/body">
  <section id="s1">
    <title><p>Глава 1. Относительные маршруты</p></title>
    <p>Парсер обязан корректно нормализовать пути со слешем в начале и переходами на уровень выше в архиве FB3<note href="#n1">[1]</note>.</p>
    <p><img src="rCoverRef"/></p>
  </section>
  <notebody id="n1">
    <title><p>1</p></title>
    <p>Сноска в русском файле FB3 с вложенными директориями пакета.</p>
  </notebody>
</fb3-body>"""

    with zipfile.ZipFile(buf_path, "w", compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml", content_types)
        z.writestr("_rels/.rels", root_rels)
        z.writestr("fb3/meta/description.xml", description)
        z.writestr("fb3/meta/_rels/description.xml.rels", desc_rels)
        z.writestr("fb3/text/body.xml", body)
        z.writestr("fb3/text/_rels/body.xml.rels", body_rels)
        z.writestr("assets/cover.png", cover_png)
    return buf_path.getvalue()


from io import BytesIO


def write_deterministic_zip(entries: list[tuple[str, bytes, int]]) -> bytes:
    """Writes a deterministic ZIP archive (fixed timestamp 2026-01-01) so SHA-256 hashes stay stable."""
    buf = BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        for arcname, payload, compress_type in entries:
            zi = zipfile.ZipInfo(filename=arcname, date_time=(2026, 1, 1, 0, 0, 0))
            zi.compress_type = compress_type
            zi.external_attr = 0o644 << 16
            z.writestr(zi, payload)
    return buf.getvalue()


def build_09_classic_epub2_ncx(cover_png: bytes, fig_png: bytes) -> bytes:
    container_xml = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>""".encode("utf-8")

    opf_xml = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="2.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
    <dc:title>Clockwork Margins &amp; Ink</dc:title>
    <dc:creator opf:role="aut" opf:file-as="Vance, Marcus">Vance, Marcus</dc:creator>
    <dc:contributor opf:role="trl">Arthur Pendleton</dc:contributor>
    <dc:language>en-US</dc:language>
    <dc:identifier id="BookId" opf:scheme="ISBN">978-9916-0-0009-0</dc:identifier>
    <dc:subject>Science Fiction, Steampunk</dc:subject>
    <dc:description>&lt;p&gt;Classic EPUB 2.0 fixture with NCX navigation, wild HTML void tags, Calibre series metadata, and endnote backlinks.&lt;/p&gt;</dc:description>
    <dc:publisher>Northern Meridian Press</dc:publisher>
    <dc:date>2025-09-14</dc:date>
    <meta name="cover" content="cover-img"/>
    <meta name="calibre:series" content="The Folio Chronicles"/>
    <meta name="calibre:series_index" content="3.0"/>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="css" href="styles/book.css" media-type="text/css"/>
    <item id="cover-img" href="images/cover%20art.png" media-type="image/png"/>
    <item id="fig-img" href="images/plate1.png" media-type="image/png"/>
    <item id="ch1" href="text/ch1.html" media-type="application/xhtml+xml"/>
    <item id="ch2" href="text/ch2.html" media-type="application/xhtml+xml"/>
    <item id="notes" href="text/notes.html" media-type="application/xhtml+xml"/>
  </manifest>
  <spine toc="ncx">
    <itemref idref="ch1"/>
    <itemref idref="ch2"/>
    <itemref idref="notes" linear="no"/>
  </spine>
  <guide>
    <reference type="cover" title="Cover" href="images/cover%20art.png"/>
  </guide>
</package>""".encode("utf-8")

    ncx_xml = """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head><meta name="dtb:uid" content="978-9916-0-0009-0"/></head>
  <docTitle><text>Clockwork Margins &amp; Ink</text></docTitle>
  <navMap>
    <navPoint id="np-1" playOrder="1">
      <navLabel><text>Chapter 1. Brass Typesetting</text></navLabel>
      <content src="text/ch1.html"/>
      <navPoint id="np-1a" playOrder="2">
        <navLabel><text>Section 1.1. Escapement Metrics</text></navLabel>
        <content src="text/ch1.html#sec1_1"/>
      </navPoint>
    </navPoint>
    <navPoint id="np-2" playOrder="3">
      <navLabel><text>Chapter 2. The Quiet Gear</text></navLabel>
      <content src="text/ch2.html"/>
    </navPoint>
  </navMap>
</ncx>""".encode("utf-8")

    css = """
    body { line-height: 1.4; }
    .calibre-italic { font-style: italic; }
    .dedication { text-align: center; text-indent: 0; margin-top: 1.2em; }
    """.encode("utf-8")

    # Deliberately includes <!DOCTYPE>, unclosed <meta>, <link>, <br>, <hr>, <img> void tags and &mdash;/&nbsp; entities!
    ch1_html = """<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">
<html xmlns="http://www.w3.org/1999/xhtml">
<head>
  <meta http-equiv="Content-Type" content="text/html; charset=utf-8">
  <link rel="stylesheet" type="text/css" href="../styles/book.css">
  <title>Chapter 1</title>
</head>
<body>
  <p class="dedication">Dedicated to offline readers everywhere.</p>
  <h1 id="c1">Chapter 1. Brass Typesetting</h1>
  <p>Every spring-driven press relied on <span class="calibre-italic">calibrated</span> brass matrices&nbsp;&mdash; see <a href="ch2.html#gear_anchor">Chapter 2</a> for the gear train<sup><a href="notes.html#n1">[1]</a></sup>.</p>
  <hr>
  <h2 id="sec1_1">Section 1.1. Escapement Metrics</h2>
  <p>Unclosed void tags like line breaks<br>and inline plates must parse without XML errors:</p>
  <img src="../images/plate1.png" alt="Plate 1">
</body>
</html>""".encode("utf-8")

    ch2_html = """<html>
<head><link rel="stylesheet" href="../styles/book.css"></head>
<body>
  <h1 id="gear_anchor">Chapter 2. The Quiet Gear</h1>
  <p>Cross-chapter internal links land directly on this chapter anchor and enable the return-to-page pill.</p>
</body>
</html>""".encode("utf-8")

    notes_html = """<html>
<body>
  <div class="footnotes">
    <p id="n1">1. Archival EPUB 2 endnote rendered cleanly inside the bottom sheet without its backlink arrow. <a href="ch1.html#c1">↩</a></p>
  </div>
</body>
</html>""".encode("utf-8")

    return write_deterministic_zip([
        ("mimetype", b"application/epub+zip", zipfile.ZIP_STORED),
        ("META-INF/container.xml", container_xml, zipfile.ZIP_DEFLATED),
        ("OEBPS/content.opf", opf_xml, zipfile.ZIP_DEFLATED),
        ("OEBPS/toc.ncx", ncx_xml, zipfile.ZIP_DEFLATED),
        ("OEBPS/styles/book.css", css, zipfile.ZIP_DEFLATED),
        ("OEBPS/images/cover art.png", cover_png, zipfile.ZIP_STORED),
        ("OEBPS/images/plate1.png", fig_png, zipfile.ZIP_STORED),
        ("OEBPS/text/ch1.html", ch1_html, zipfile.ZIP_DEFLATED),
        ("OEBPS/text/ch2.html", ch2_html, zipfile.ZIP_DEFLATED),
        ("OEBPS/text/notes.html", notes_html, zipfile.ZIP_DEFLATED),
    ])


def make_minimal_sfnt_ttf() -> bytes:
    """Builds a minimal syntactically valid TrueType SFNT binary (0x00010000 magic, 1 table) for deterministic font de-obfuscation tests."""
    # Try loading real bundled PT Serif regular from repo if available so Android Typeface.createFromFile can also load it on device!
    repo_font = Path(__file__).resolve().parents[4] / "app" / "src" / "main" / "assets" / "fonts" / "pt_serif_regular.ttf"
    if repo_font.exists():
        return repo_font.read_bytes()
    payload = b"FolioEmbeddedTestFontPayload" * 64
    num_tables = 1
    header = struct.pack(">IHHHH", 0x00010000, num_tables, 16, 0, 0)
    entry = b"name" + struct.pack(">III", 0x12345678, 12 + 16, len(payload))
    return header + entry + payload


def idpf_obfuscate_font(font_bytes: bytes, uid: str) -> bytes:
    key = hashlib.sha1(uid.strip().encode("utf-8")).digest()
    out = bytearray(font_bytes)
    limit = min(len(out), 1040)
    for i in range(limit):
        out[i] ^= key[i % 20]
    return bytes(out)


def build_10_rich_epub3_typography_ru(cover_png: bytes) -> bytes:
    uid = "urn:uuid:77889900-aabb-ccdd-eeff-112233445566"
    raw_ttf = make_minimal_sfnt_ttf()
    obf_ttf = idpf_obfuscate_font(raw_ttf, uid)

    container_xml = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="EPUB/package.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>""".encode("utf-8")

    encryption_xml = """<?xml version="1.0" encoding="UTF-8"?>
<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
            xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
  <enc:EncryptedData>
    <enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
    <enc:CipherData>
      <enc:CipherReference URI="EPUB/fonts/PublisherSerif.ttf"/>
    </enc:CipherData>
  </enc:EncryptedData>
</encryption>""".encode("utf-8")

    opf_xml = f"""<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id" xml:lang="ru">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="pub-id">{uid}</dc:identifier>
    <dc:title id="t1">Искусство издательской полосы</dc:title>
    <meta refines="#t1" property="title-type">main</meta>
    <dc:title id="t2">Типографика EPUB 3</dc:title>
    <meta refines="#t2" property="title-type">subtitle</meta>
    <dc:creator id="c1">Белова, Ирина Павловна</dc:creator>
    <meta refines="#c1" property="role" scheme="marc:relators">aut</meta>
    <dc:language>ru-RU</dc:language>
    <dc:subject>Дизайн; Типографика</dc:subject>
    <dc:description>Эталонная русская книга EPUB 3 со встроенным обфусцированным шрифтом, навигацией nav, эпиграфом и всплывающими сносками aside.</dc:description>
    <meta id="col1" property="belongs-to-collection">Библиотека Фолио</meta>
    <meta refines="#col1" property="group-position">3</meta>
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>
    <item id="font-reg" href="fonts/PublisherSerif.ttf" media-type="application/vnd.ms-opentype"/>
    <item id="css" href="css/publisher.css" media-type="text/css"/>
    <item id="ch1" href="xhtml/ch1.xhtml" media-type="application/xhtml+xml"/>
    <item id="ch2" href="xhtml/ch2.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine>
    <itemref idref="nav" linear="no"/>
    <itemref idref="ch1"/>
    <itemref idref="ch2"/>
  </spine>
</package>""".encode("utf-8")

    nav_xhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<body>
  <nav epub:type="toc" id="toc">
    <h1>Содержание</h1>
    <ol>
      <li><a href="xhtml/ch1.xhtml">Глава 1. Шрифт и ритм</a></li>
      <li><a href="xhtml/ch2.xhtml">Глава 2. Живая колонка</a></li>
    </ol>
  </nav>
</body>
</html>""".encode("utf-8")

    publisher_css = """
    @font-face {
      font-family: "PublisherSerif";
      src: url("../fonts/PublisherSerif.ttf");
      font-weight: normal;
      font-style: normal;
    }
    body {
      font-family: "PublisherSerif", serif;
      line-height: 1.45;
    }
    p {
      text-indent: 1.5em;
    }
    p.lead {
      text-indent: 0;
    }
    p.scene-break {
      text-align: center;
      text-indent: 0;
      margin-top: 1.2em;
      margin-bottom: 1.2em;
    }
    p.signature {
      text-align: right;
      text-indent: 0;
    }
    h1 {
      font-size: 1.35em;
      text-align: left;
    }
    """.encode("utf-8")

    ch1_xhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><link rel="stylesheet" type="text/css" href="../css/publisher.css"/></head>
<body>
  <section id="sec1">
    <h1>Глава 1. Шрифт и ритм</h1>
    <blockquote epub:type="epigraph">
      <p>Шрифт — это голос книги, звучащий в тишине.</p>
      <footer>И. Белова</footer>
    </blockquote>
    <p class="lead">Первый абзац после заголовка сверстан без абзацного отступа по правилам издательского CSS и содержит семантическую сноску<a epub:type="noteref" href="#fn1">[1]</a>.</p>
    <p class="scene-break">* * *</p>
    <p>Следующий абзац проверяет рентгеноэлектрокардиографический перенос и переход во <a href="ch2.xhtml#sec2">вторую главу</a>.</p>
    <aside epub:type="footnote" id="fn1">
      <p>Сноска EPUB 3 из тега aside: извлекается во всплывающую панель и не дублируется посреди основного текста главы.</p>
    </aside>
  </section>
</body>
</html>""".encode("utf-8")

    ch2_xhtml = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><link rel="stylesheet" type="text/css" href="../css/publisher.css"/></head>
<body>
  <section id="sec2">
    <h1>Глава 2. Живая колонка</h1>
    <p class="lead">При отключении издательской вёрстки Folio мгновенно возвращает стандартные отступы и пользовательский шрифт без потери позиции чтения.</p>
    <p class="signature">Таллинн, 2026</p>
  </section>
</body>
</html>""".encode("utf-8")

    return write_deterministic_zip([
        ("mimetype", b"application/epub+zip", zipfile.ZIP_STORED),
        ("META-INF/container.xml", container_xml, zipfile.ZIP_DEFLATED),
        ("META-INF/encryption.xml", encryption_xml, zipfile.ZIP_DEFLATED),
        ("EPUB/package.opf", opf_xml, zipfile.ZIP_DEFLATED),
        ("EPUB/nav.xhtml", nav_xhtml, zipfile.ZIP_DEFLATED),
        ("EPUB/css/publisher.css", publisher_css, zipfile.ZIP_DEFLATED),
        ("EPUB/fonts/PublisherSerif.ttf", obf_ttf, zipfile.ZIP_DEFLATED),
        ("EPUB/images/cover.png", cover_png, zipfile.ZIP_STORED),
        ("EPUB/xhtml/ch1.xhtml", ch1_xhtml, zipfile.ZIP_DEFLATED),
        ("EPUB/xhtml/ch2.xhtml", ch2_xhtml, zipfile.ZIP_DEFLATED),
    ])


def build_11_drm_encrypted_epub() -> bytes:
    container_xml = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>""".encode("utf-8")

    encryption_xml = """<?xml version="1.0" encoding="UTF-8"?>
<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"
            xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
  <enc:EncryptedData>
    <enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
    <enc:CipherData>
      <enc:CipherReference URI="OEBPS/ch1.xhtml"/>
    </enc:CipherData>
  </enc:EncryptedData>
</encryption>""".encode("utf-8")

    opf_xml = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">drm-test-001</dc:identifier>
    <dc:title>Locked DRM Volume</dc:title>
    <dc:language>en</dc:language>
  </metadata>
  <manifest>
    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine>
    <itemref idref="ch1"/>
  </spine>
</package>""".encode("utf-8")

    return write_deterministic_zip([
        ("mimetype", b"application/epub+zip", zipfile.ZIP_STORED),
        ("META-INF/container.xml", container_xml, zipfile.ZIP_DEFLATED),
        ("META-INF/encryption.xml", encryption_xml, zipfile.ZIP_DEFLATED),
        ("OEBPS/content.opf", opf_xml, zipfile.ZIP_DEFLATED),
        ("OEBPS/ch1.xhtml", b"\x00\x11\x22\x33\x44\x55ENCRYPTED_AES_PAYLOAD", zipfile.ZIP_STORED),
    ])


def generate_all(out_dir: Path) -> list[dict]:
    out_dir.mkdir(parents=True, exist_ok=True)
    cover_navy = make_png(160, 240, (19, 25, 46), (38, 47, 171))
    cover_teal = make_png(160, 240, (10, 82, 62), (16, 204, 154))
    fig_sepia = make_png(200, 120, (249, 242, 226), (228, 222, 194))

    cover_navy_b64 = base64.b64encode(cover_navy).decode("ascii")
    cover_teal_b64 = base64.b64encode(cover_teal).decode("ascii")
    fig_sepia_b64 = base64.b64encode(fig_sepia).decode("ascii")

    manifest: list[dict] = []

    def write_fixture(filename: str, payload: bytes, meta: dict):
        p = out_dir / filename
        p.write_bytes(payload)
        entry = {
            "filename": filename,
            "sha256": hashlib.sha256(payload).hexdigest(),
            "sizeBytes": len(payload),
            **meta,
        }
        manifest.append(entry)

    # 01
    f01 = build_01_clean_utf8_rich(cover_navy_b64, fig_sepia_b64)
    write_fixture("01_clean_utf8_rich.fb2", f01, {
        "valid": True,
        "format": "FB2",
        "title": "Architects of Silent Paper",
        "authors": ["Elena Viktorovna Morozova", "Marcus Vance"],
        "seriesName": "The Folio Chronicles",
        "seriesNumber": 1,
        "lang": "en",
        "hasCover": True,
        "tocCount": 3,
        "footnoteCount": 2,
        "canarySubstrings": [
            "Paper remembers even when the network forgets.",
            "electroencephalographic instrumentation",
            "Where sepia light and ink are bound.",
            "#F9F2E2",
        ],
    })

    # 02
    f02 = build_02_win1251_cyrillic(cover_teal_b64)
    write_fixture("02_win1251_cyrillic.fb2", f02, {
        "valid": True,
        "format": "FB2",
        "title": "Тишина бумажного переплета",
        "authors": ["Алексей Николаевич Соколов"],
        "seriesName": "Библиотека Фолио",
        "seriesNumber": 1,
        "lang": "ru",
        "hasCover": True,
        "tocCount": 2,
        "footnoteCount": 1,
        "canarySubstrings": [
            "рентгеноэлектрокардиографический",
            "«Настоящая читалка обязана безупречно расставлять русские переносы",
            "Мягкий оттенок сепии",
        ],
    })

    # 03
    f03 = build_03_misdeclared_entities()
    write_fixture("03_misdeclared_entities.fb2", f03, {
        "valid": True,
        "format": "FB2",
        "title": "Архив R&D & Co.",
        "authors": ["Дмитрий Крылов"],
        "seriesName": None,
        "seriesNumber": None,
        "lang": "ru",
        "hasCover": False,
        "tocCount": 1,
        "footnoteCount": 0,
        "canarySubstrings": [
            "Лаборатория R&D & Co.",
            "символы AT&T, R&D",
            "«без объявления сущностей»…",
        ],
    })

    # 04: Multi-dot .fb2.zip with a decoy readme.txt first in the ZIP
    z04 = BytesIO()
    with zipfile.ZipFile(z04, "w", compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr("00_readme.txt", "Downloaded from local archive. Open the .fb2 entry.")
        z.writestr("books/sokolov_tishina.fb2", f02)
    write_fixture("04_multidot.author.title.fb2.zip", z04.getvalue(), {
        "valid": True,
        "format": "FB2",
        "title": "Тишина бумажного переплета",
        "authors": ["Алексей Николаевич Соколов"],
        "seriesName": "Библиотека Фолио",
        "seriesNumber": 1,
        "lang": "ru",
        "hasCover": True,
        "tocCount": 2,
        "footnoteCount": 1,
        "canarySubstrings": ["рентгеноэлектрокардиографический"],
    })

    # 05: Coverless .fbz archive
    coverless_xml = """<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
  <description>
    <title-info>
      <genre>sci_philosophy</genre>
      <author><first-name>Nora</first-name><last-name>Kask</last-name></author>
      <book-title>Notes Without a Jacket</book-title>
      <lang>en</lang>
    </title-info>
  </description>
  <body>
    <section id="c1">
      <title><p>1. Unbound Leaves</p></title>
      <p>Verifies that .fbz archives without binary covers generate a clean typographic placeholder cover in Folio.</p>
    </section>
  </body>
</FictionBook>""".encode("utf-8")
    z05 = BytesIO()
    with zipfile.ZipFile(z05, "w", compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr("notes_without_jacket.fb2", coverless_xml)
    write_fixture("05_coverless_archive.fbz", z05.getvalue(), {
        "valid": True,
        "format": "FB2",
        "title": "Notes Without a Jacket",
        "authors": ["Nora Kask"],
        "seriesName": None,
        "seriesNumber": None,
        "lang": "en",
        "hasCover": False,
        "tocCount": 1,
        "footnoteCount": 0,
        "canarySubstrings": ["typographic placeholder cover in Folio"],
    })

    # 06: Standard OPC .fb3
    f06 = build_06_standard_opc_fb3(cover_navy, fig_sepia)
    write_fixture("06_standard_opc.fb3", f06, {
        "valid": True,
        "format": "FB3",
        "title": "The Open Packaging Handbook",
        "authors": ["Clara Lindqvist"],
        "seriesName": "The Folio Chronicles",
        "seriesNumber": 2,
        "lang": "en",
        "hasCover": True,
        "tocCount": 2,
        "footnoteCount": 1,
        "canarySubstrings": [
            "Clean relationships make resilient books.",
            "Zero Base64 decoding overhead",
            "two-column landscape layouts",
        ],
    })

    # 07: Relative-rels Russian .fb3
    f07 = build_07_relative_rels_ru_fb3(cover_teal)
    write_fixture("07_relative_rels_ru.fb3", f07, {
        "valid": True,
        "format": "FB3",
        "title": "Геометрия страницы",
        "authors": ["Ирина Белова"],
        "seriesName": "Библиотека Фолио",
        "seriesNumber": 2,
        "lang": "ru",
        "hasCover": True,
        "tocCount": 1,
        "footnoteCount": 1,
        "canarySubstrings": [
            "нормализовать пути со слешем в начале",
        ],
    })

    # 08: Corrupt / truncated XML
    corrupt_bytes = b'<?xml version="1.0" encoding="utf-8"?><FictionBook><description><title-info><book-title>Broken'
    write_fixture("08_corrupt_truncated.fb2", corrupt_bytes, {
        "valid": False,
        "format": "FB2",
        "expectedError": "CorruptOrIncompleteBook",
    })

    # 09: Classic EPUB 2 with NCX, wild HTML void tags, URL-encoded cover path, Calibre series #3, and endnotes
    f09 = build_09_classic_epub2_ncx(cover_navy, fig_sepia)
    write_fixture("09_classic_epub2_ncx.epub", f09, {
        "valid": True,
        "format": "EPUB",
        "title": "Clockwork Margins & Ink",
        "authors": ["Marcus Vance"],
        "seriesName": "The Folio Chronicles",
        "seriesNumber": 3,
        "lang": "en",
        "hasCover": True,
        "tocCount": 3,
        "footnoteCount": 1,
        "canarySubstrings": [
            "Dedicated to offline readers everywhere.",
            "calibrated brass matrices",
            "Cross-chapter internal links land directly on this chapter anchor",
        ],
    })

    # 10: Rich Russian EPUB 3 with IDPF-obfuscated embedded TTF font, @font-face CSS, Nav TOC, and <aside> footnote
    f10 = build_10_rich_epub3_typography_ru(cover_teal)
    write_fixture("10_rich_epub3_typography_ru.epub", f10, {
        "valid": True,
        "format": "EPUB",
        "title": "Искусство издательской полосы",
        "authors": ["Ирина Павловна Белова"],
        "seriesName": "Библиотека Фолио",
        "seriesNumber": 3,
        "lang": "ru",
        "hasCover": True,
        "tocCount": 2,
        "footnoteCount": 1,
        "canarySubstrings": [
            "Шрифт — это голос книги, звучащий в тишине.",
            "рентгеноэлектрокардиографический перенос",
            "Таллинн, 2026",
        ],
    })

    # 11: DRM-encrypted EPUB (must fail cleanly with DrmProtectedBook)
    f11 = build_11_drm_encrypted_epub()
    write_fixture("11_drm_encrypted.epub", f11, {
        "valid": False,
        "format": "EPUB",
        "expectedError": "DrmProtectedBook",
    })

    manifest_path = out_dir / "manifest.json"
    manifest_path.write_text(json.dumps({"version": 1, "fixtures": manifest}, ensure_ascii=False, indent=2), encoding="utf-8")
    return manifest


def push_to_adb(out_dir: Path, manifest: list[dict], serial: str | None) -> int:
    adb = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
    if not os.path.exists(adb):
        adb = "adb"

    base_cmd = [adb] + (["-s", serial] if serial else [])
    res = subprocess.run([adb, "devices"], capture_output=True, text=True)
    if "daemon not running" in (res.stdout + res.stderr):
        time.sleep(2)
        res = subprocess.run([adb, "devices"], capture_output=True, text=True)

    remote_dir = "/sdcard/Download/FolioTestBooks"
    subprocess.run(base_cmd + ["shell", f"mkdir -p {remote_dir}"], check=True)
    pushed = 0
    for item in manifest:
        if not item.get("valid", False):
            continue
        local_file = out_dir / item["filename"]
        subprocess.run(base_cmd + ["push", str(local_file), f"{remote_dir}/{item['filename']}"], check=True)
        pushed += 1
    print(f"[OK] Pushed {pushed} valid test books to {remote_dir}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate FB2/FB3 edge-case test corpus for Folio.")
    parser.add_argument("--out", required=True, help="Output directory for generated fixtures and manifest.json")
    parser.add_argument("--push-adb", action="store_true", help="Also push valid fixtures to /sdcard/Download/FolioTestBooks")
    parser.add_argument("--serial", default=None, help="Optional ADB device serial")
    args = parser.parse_args()

    out_dir = Path(args.out).resolve()
    manifest = generate_all(out_dir)
    print(f"[OK] Generated {len(manifest)} fixtures + manifest.json in {out_dir}")
    for m in manifest:
        status = "VALID" if m.get("valid") else "CORRUPT_TEST"
        print(f"  - {m['filename']} ({m['sizeBytes']} bytes) [{m['format']} | {status}]")

    if args.push_adb:
        return push_to_adb(out_dir, manifest, args.serial)
    return 0


if __name__ == "__main__":
    sys.exit(main())
