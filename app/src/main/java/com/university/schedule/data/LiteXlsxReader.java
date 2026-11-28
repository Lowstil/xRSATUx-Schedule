package com.university.schedule.data;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * Lightweight, zero-dependency streaming OOXML (.xlsx) reader backed solely by
 * {@link ZipInputStream} and {@link SAXParserFactory}.
 *
 * Works identically on Android API 26–36 and standard JVM unit tests without
 * Apache POI or commons-compress.
 */
public final class LiteXlsxReader {

    public static final long DEFAULT_MAX_COMPRESSED_BYTES = 50L * 1024 * 1024;   // 50 MB
    public static final long DEFAULT_MAX_UNCOMPRESSED_BYTES = 100L * 1024 * 1024; // 100 MB
    public static final int DEFAULT_MAX_ENTRIES = 1000;

    private static final int COPY_BUFFER_SIZE = 8192;

    /** Thrown when an input stream is not a valid or safe OOXML .xlsx archive. */
    public static final class XlsxFormatException extends IOException {
        public XlsxFormatException(String message) {
            super(message);
        }

        public XlsxFormatException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public enum CellType {
        STRING,
        NUMERIC,
        BOOLEAN,
        BLANK
    }

    public static final class CellValue {
        public final CellType type;
        public final String stringValue;
        public final double numericValue;
        public final boolean booleanValue;
        public final boolean dateFormatted;

        private CellValue(CellType type, String stringValue, double numericValue,
                          boolean booleanValue, boolean dateFormatted) {
            this.type = type;
            this.stringValue = stringValue;
            this.numericValue = numericValue;
            this.booleanValue = booleanValue;
            this.dateFormatted = dateFormatted;
        }

        public static CellValue ofString(String s) {
            return new CellValue(CellType.STRING, s, 0d, false, false);
        }

        public static CellValue ofNumeric(double v, boolean dateFormatted) {
            return new CellValue(CellType.NUMERIC, null, v, false, dateFormatted);
        }

        public static CellValue ofBoolean(boolean b) {
            return new CellValue(CellType.BOOLEAN, null, 0d, b, false);
        }

        public String asDisplayString() {
            switch (type) {
                case STRING:
                    return stringValue;
                case NUMERIC:
                    return String.valueOf((int) numericValue);
                case BOOLEAN:
                    return String.valueOf(booleanValue);
                default:
                    return null;
            }
        }
    }

    public static final class CellRange {
        public final int firstRow;
        public final int lastRow;
        public final int firstCol;
        public final int lastCol;

        public CellRange(int firstRow, int lastRow, int firstCol, int lastCol) {
            this.firstRow = firstRow;
            this.lastRow = lastRow;
            this.firstCol = firstCol;
            this.lastCol = lastCol;
        }
    }

    public static final class RowData {
        private final Map<Integer, CellValue> cells = new HashMap<>();
        private int lastCellNum = 0;

        void put(int colIndex, CellValue value) {
            if (colIndex < 0 || value == null) return;
            cells.put(colIndex, value);
            if (colIndex + 1 > lastCellNum) {
                lastCellNum = colIndex + 1;
            }
        }

        public CellValue getCell(int colIndex) {
            return cells.get(colIndex);
        }

        public int getLastCellNum() {
            return lastCellNum;
        }
    }

    public static final class SheetData {
        private final String name;
        private final Map<Integer, RowData> rows = new HashMap<>();
        private final List<CellRange> mergedRegions = new ArrayList<>();
        private int lastRowNum = -1;

        SheetData(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        public RowData getRow(int rowIndex) {
            return rows.get(rowIndex);
        }

        public int getLastRowNum() {
            return lastRowNum;
        }

        public List<CellRange> getMergedRegions() {
            return Collections.unmodifiableList(mergedRegions);
        }

        RowData getOrCreateRow(int rowIndex) {
            RowData row = rows.get(rowIndex);
            if (row == null) {
                row = new RowData();
                rows.put(rowIndex, row);
            }
            if (rowIndex > lastRowNum) {
                lastRowNum = rowIndex;
            }
            return row;
        }

        void addMergedRegion(CellRange range) {
            mergedRegions.add(range);
        }

        /**
         * Propagates top-left cell values across merged regions into any empty cells
         * within each merged range.
         */
        void propagateMergedCells() {
            for (CellRange range : mergedRegions) {
                RowData topRow = rows.get(range.firstRow);
                if (topRow == null) continue;
                CellValue topLeft = topRow.getCell(range.firstCol);
                if (topLeft == null) continue;
                for (int r = range.firstRow; r <= range.lastRow; r++) {
                    RowData row = getOrCreateRow(r);
                    for (int c = range.firstCol; c <= range.lastCol; c++) {
                        if (r == range.firstRow && c == range.firstCol) continue;
                        if (row.getCell(c) == null) {
                            row.put(c, topLeft);
                        }
                    }
                }
            }
        }
    }

    public static final class SheetMeta {
        public final String name;
        public final String relId;
        public final String targetPath;

        SheetMeta(String name, String relId, String targetPath) {
            this.name = name;
            this.relId = relId;
            this.targetPath = targetPath;
        }
    }

    public static final class WorkbookData {
        private final List<SheetMeta> sheets;
        private final Map<String, byte[]> xmlEntries;
        private final boolean date1904;
        private List<String> sharedStrings;
        private Set<Integer> dateStyleIndices;

        WorkbookData(List<SheetMeta> sheets, Map<String, byte[]> xmlEntries, boolean date1904) {
            this.sheets = sheets;
            this.xmlEntries = xmlEntries;
            this.date1904 = date1904;
        }

        public int getNumberOfSheets() {
            return sheets.size();
        }

        public String getSheetName(int index) {
            return sheets.get(index).name;
        }

        public List<String> getSheetNames() {
            List<String> names = new ArrayList<>(sheets.size());
            for (SheetMeta meta : sheets) {
                names.add(meta.name);
            }
            return names;
        }

        public boolean isDate1904() {
            return date1904;
        }

        public SheetData readSheet(int index) throws IOException {
            return readSheet(index, false);
        }

        public SheetData readSheet(int index, boolean propagateMergedCells) throws IOException {
            if (index < 0 || index >= sheets.size()) {
                throw new IndexOutOfBoundsException("Sheet index out of bounds: " + index);
            }
            SheetMeta meta = sheets.get(index);
            byte[] sheetBytes = xmlEntries.get(meta.targetPath);
            if (sheetBytes == null) {
                throw new XlsxFormatException("Worksheet entry not found in OOXML archive: " + meta.targetPath);
            }
            List<String> sst = getSharedStrings();
            Set<Integer> dateStyles = getDateStyleIndices();
            SheetData data = parseWorksheetXml(meta.name, sheetBytes, sst, dateStyles);
            if (propagateMergedCells) {
                data.propagateMergedCells();
            }
            return data;
        }

        private List<String> getSharedStrings() throws IOException {
            if (sharedStrings == null) {
                byte[] bytes = xmlEntries.get("xl/sharedStrings.xml");
                if (bytes != null) {
                    sharedStrings = parseSharedStringsXml(bytes);
                } else {
                    sharedStrings = Collections.emptyList();
                }
            }
            return sharedStrings;
        }

        private Set<Integer> getDateStyleIndices() throws IOException {
            if (dateStyleIndices == null) {
                byte[] bytes = xmlEntries.get("xl/styles.xml");
                if (bytes != null) {
                    dateStyleIndices = parseDateStyleIndicesXml(bytes);
                } else {
                    dateStyleIndices = Collections.emptySet();
                }
            }
            return dateStyleIndices;
        }
    }

    private LiteXlsxReader() {
    }

    public static WorkbookData open(InputStream in) throws IOException {
        return open(in, DEFAULT_MAX_COMPRESSED_BYTES, DEFAULT_MAX_UNCOMPRESSED_BYTES, DEFAULT_MAX_ENTRIES);
    }

    public static WorkbookData open(InputStream in, long maxCompressedBytes,
                                    long maxUncompressedBytes, int maxEntries) throws IOException {
        if (in == null) {
            throw new XlsxFormatException("InputStream is null");
        }
        Map<String, byte[]> xmlEntries = new HashMap<>();
        long totalUncompressed = 0L;
        int entryCount = 0;

        try (ZipInputStream zis = new ZipInputStream(new BoundedInputStream(in, maxCompressedBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > maxEntries) {
                    throw new XlsxFormatException("ZIP archive exceeds maximum entry count (" + maxEntries + ")");
                }
                String normalized = normalizeAndValidateEntryName(entry.getName());
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                if (isRelevantEntry(normalized)) {
                    long remaining = maxUncompressedBytes - totalUncompressed;
                    byte[] data = readEntryBounded(zis, remaining);
                    totalUncompressed += data.length;
                    xmlEntries.put(normalized, data);
                }
                zis.closeEntry();
            }
        }

        if (entryCount == 0) {
            throw new XlsxFormatException("Not a valid ZIP/OOXML file (0 entries)");
        }

        byte[] workbookBytes = xmlEntries.get("xl/workbook.xml");
        if (workbookBytes == null) {
            throw new XlsxFormatException("Not a valid OOXML workbook: missing xl/workbook.xml");
        }

        Map<String, String> rels = new HashMap<>();
        byte[] relsBytes = xmlEntries.get("xl/_rels/workbook.xml.rels");
        if (relsBytes != null) {
            parseWorkbookRelsXml(relsBytes, rels);
        }

        WorkbookXmlResult wbResult = parseWorkbookXml(workbookBytes, rels);
        return new WorkbookData(wbResult.sheets, xmlEntries, wbResult.date1904);
    }

    /** Converts an Excel serial date number to {@link LocalDate}. */
    public static LocalDate excelSerialToLocalDate(double serial, boolean date1904) {
        long wholeDays = (long) Math.floor(serial);
        if (date1904) {
            return LocalDate.of(1904, 1, 1).plusDays(wholeDays);
        }
        // Excel 1900 date system erroneously treats 1900 as a leap year (serial 60 = 1900-02-29)
        if (wholeDays >= 61) {
            return LocalDate.of(1899, 12, 30).plusDays(wholeDays);
        }
        return LocalDate.of(1899, 12, 31).plusDays(wholeDays);
    }

    /** Parses an A1-style column prefix (e.g. "A1" -> 0, "BC42" -> 54). */
    public static int parseColIndex(String cellRef) {
        if (cellRef == null || cellRef.isEmpty()) return -1;
        int col = 0;
        boolean foundLetter = false;
        for (int i = 0; i < cellRef.length(); i++) {
            char ch = cellRef.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                col = col * 26 + (ch - 'A' + 1);
                foundLetter = true;
            } else if (ch >= 'a' && ch <= 'z') {
                col = col * 26 + (ch - 'a' + 1);
                foundLetter = true;
            } else {
                break;
            }
        }
        return foundLetter ? col - 1 : -1;
    }

    /** Parses the 0-based row index from an A1-style reference (e.g. "BC42" -> 41). */
    public static int parseRowIndex(String cellRef) {
        if (cellRef == null || cellRef.isEmpty()) return -1;
        int i = 0;
        while (i < cellRef.length() && !Character.isDigit(cellRef.charAt(i))) {
            i++;
        }
        if (i >= cellRef.length()) return -1;
        try {
            return Integer.parseInt(cellRef.substring(i)) - 1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean isRelevantEntry(String name) {
        if ("xl/workbook.xml".equals(name)
                || "xl/_rels/workbook.xml.rels".equals(name)
                || "xl/sharedStrings.xml".equals(name)
                || "xl/styles.xml".equals(name)) {
            return true;
        }
        return name.startsWith("xl/worksheets/") && name.endsWith(".xml");
    }

    private static String normalizeAndValidateEntryName(String rawName) throws XlsxFormatException {
        if (rawName == null || rawName.isEmpty()) {
            throw new XlsxFormatException("Empty ZIP entry name");
        }
        String normalized = rawName.replace('\\', '/');
        if (normalized.startsWith("/") || normalized.contains("..")) {
            throw new XlsxFormatException("Unsafe ZIP entry path (Zip Slip blocked): " + rawName);
        }
        return normalized;
    }

    private static byte[] readEntryBounded(InputStream zis, long maxBytes) throws IOException {
        if (maxBytes <= 0) {
            throw new XlsxFormatException("ZIP uncompressed size exceeds safety limit (Zip Bomb blocked)");
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[COPY_BUFFER_SIZE];
        long total = 0L;
        int n;
        while ((n = zis.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                throw new XlsxFormatException("ZIP uncompressed size exceeds safety limit (Zip Bomb blocked)");
            }
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    private static SAXParser createSecureSaxParser() throws IOException {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setValidating(false);
            trySetFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
            trySetFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
            trySetFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
            trySetFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            return factory.newSAXParser();
        } catch (ParserConfigurationException | SAXException e) {
            throw new XlsxFormatException("Failed to initialize SAX parser", e);
        }
    }

    private static void trySetFeature(SAXParserFactory factory, String feature, boolean value) {
        try {
            factory.setFeature(feature, value);
        } catch (Exception ignored) {
            // Android's Expat-backed SAXParserFactory may not recognize Xerces-specific features
        }
    }

    private static void parseXml(byte[] xmlBytes, DefaultHandler handler) throws IOException {
        SAXParser parser = createSecureSaxParser();
        try {
            parser.parse(new InputSource(new ByteArrayInputStream(xmlBytes)), handler);
        } catch (SAXException e) {
            throw new XlsxFormatException("Malformed OOXML XML content: " + e.getMessage(), e);
        }
    }

    private static void parseWorkbookRelsXml(byte[] xmlBytes, final Map<String, String> rels) throws IOException {
        parseXml(xmlBytes, new DefaultHandler() {
            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                if ("Relationship".equals(stripPrefix(qName))) {
                    String id = attrs.getValue("Id");
                    String target = attrs.getValue("Target");
                    if (id != null && target != null) {
                        rels.put(id, resolveWorkbookTarget(target));
                    }
                }
            }
        });
    }

    private static String resolveWorkbookTarget(String target) {
        String clean = target.replace('\\', '/');
        if (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (clean.startsWith("xl/")) {
            return clean;
        }
        return "xl/" + clean;
    }

    private static final class WorkbookXmlResult {
        final List<SheetMeta> sheets = new ArrayList<>();
        boolean date1904 = false;
    }

    private static WorkbookXmlResult parseWorkbookXml(byte[] xmlBytes, final Map<String, String> rels) throws IOException {
        final WorkbookXmlResult result = new WorkbookXmlResult();
        parseXml(xmlBytes, new DefaultHandler() {
            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                String tag = stripPrefix(qName);
                if ("workbookPr".equals(tag)) {
                    String d1904 = attrs.getValue("date1904");
                    if ("1".equals(d1904) || "true".equalsIgnoreCase(d1904)) {
                        result.date1904 = true;
                    }
                } else if ("sheet".equals(tag)) {
                    String name = attrs.getValue("name");
                    String relId = attrs.getValue("r:id");
                    if (relId == null) {
                        relId = attrs.getValue("id");
                    }
                    String target = relId != null ? rels.get(relId) : null;
                    if (target == null) {
                        target = "xl/worksheets/sheet" + (result.sheets.size() + 1) + ".xml";
                    }
                    result.sheets.add(new SheetMeta(name != null ? name : "", relId, target));
                }
            }
        });
        return result;
    }

    private static List<String> parseSharedStringsXml(byte[] xmlBytes) throws IOException {
        final List<String> strings = new ArrayList<>();
        parseXml(xmlBytes, new DefaultHandler() {
            private final StringBuilder sb = new StringBuilder();
            private boolean inSi = false;
            private boolean inT = false;
            private boolean inPhonetic = false;

            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                String tag = stripPrefix(qName);
                if ("si".equals(tag)) {
                    inSi = true;
                    sb.setLength(0);
                } else if ("rPh".equals(tag)) {
                    inPhonetic = true;
                } else if ("t".equals(tag) && inSi && !inPhonetic) {
                    inT = true;
                }
            }

            @Override
            public void characters(char[] ch, int start, int length) {
                if (inT) {
                    sb.append(ch, start, length);
                }
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                String tag = stripPrefix(qName);
                if ("t".equals(tag)) {
                    inT = false;
                } else if ("rPh".equals(tag)) {
                    inPhonetic = false;
                } else if ("si".equals(tag)) {
                    strings.add(sb.toString());
                    inSi = false;
                }
            }
        });
        return strings;
    }

    private static Set<Integer> parseDateStyleIndicesXml(byte[] xmlBytes) throws IOException {
        final Map<Integer, String> customFormats = new HashMap<>();
        final Set<Integer> dateStyles = new HashSet<>();

        parseXml(xmlBytes, new DefaultHandler() {
            private boolean inCellXfs = false;
            private int xfIndex = 0;

            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                String tag = stripPrefix(qName);
                if ("numFmt".equals(tag)) {
                    String idStr = attrs.getValue("numFmtId");
                    String code = attrs.getValue("formatCode");
                    if (idStr != null && code != null) {
                        try {
                            customFormats.put(Integer.parseInt(idStr), code);
                        } catch (NumberFormatException ignored) { }
                    }
                } else if ("cellXfs".equals(tag)) {
                    inCellXfs = true;
                    xfIndex = 0;
                } else if ("xf".equals(tag) && inCellXfs) {
                    String numFmtIdStr = attrs.getValue("numFmtId");
                    if (numFmtIdStr != null) {
                        try {
                            int numFmtId = Integer.parseInt(numFmtIdStr);
                            if (isDateFormat(numFmtId, customFormats.get(numFmtId))) {
                                dateStyles.add(xfIndex);
                            }
                        } catch (NumberFormatException ignored) { }
                    }
                    xfIndex++;
                }
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                if ("cellXfs".equals(stripPrefix(qName))) {
                    inCellXfs = false;
                }
            }
        });
        return dateStyles;
    }

    static boolean isDateFormat(int numFmtId, String formatCode) {
        if ((numFmtId >= 14 && numFmtId <= 22)
                || (numFmtId >= 27 && numFmtId <= 36)
                || (numFmtId >= 45 && numFmtId <= 47)
                || (numFmtId >= 50 && numFmtId <= 58)
                || (numFmtId >= 71 && numFmtId <= 81)) {
            return true;
        }
        if (formatCode == null || formatCode.isEmpty()) {
            return false;
        }
        // Strip quoted literals, bracketed locale/color codes, and escaped characters
        StringBuilder cleaned = new StringBuilder();
        boolean inQuotes = false;
        boolean inBrackets = false;
        for (int i = 0; i < formatCode.length(); i++) {
            char c = formatCode.charAt(i);
            if (c == '\\' && i + 1 < formatCode.length()) {
                i++;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
                continue;
            }
            if (inQuotes) continue;
            if (c == '[') {
                inBrackets = true;
                continue;
            }
            if (c == ']') {
                inBrackets = false;
                continue;
            }
            if (inBrackets) continue;
            cleaned.append(c);
        }
        String low = cleaned.toString().toLowerCase(Locale.ROOT);
        return low.contains("yy") || low.contains("dd") || low.contains("mm")
                || (low.contains("d") && low.contains("m"));
    }

    private static SheetData parseWorksheetXml(String sheetName, byte[] xmlBytes,
                                               final List<String> sharedStrings,
                                               final Set<Integer> dateStyles) throws IOException {
        final SheetData sheet = new SheetData(sheetName);
        parseXml(xmlBytes, new DefaultHandler() {
            private RowData currentRow;
            private int currentRowIndex = -1;
            private int nextColIndex = 0;

            private boolean inCell = false;
            private int cellColIndex = -1;
            private String cellType = null;
            private int cellStyleIndex = -1;

            private boolean inV = false;
            private boolean inIs = false;
            private boolean inT = false;
            private final StringBuilder textBuf = new StringBuilder();

            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                String tag = stripPrefix(qName);
                if ("row".equals(tag)) {
                    String rAttr = attrs.getValue("r");
                    if (rAttr != null) {
                        try {
                            currentRowIndex = Integer.parseInt(rAttr) - 1;
                        } catch (NumberFormatException e) {
                            currentRowIndex++;
                        }
                    } else {
                        currentRowIndex++;
                    }
                    currentRow = sheet.getOrCreateRow(currentRowIndex);
                    nextColIndex = 0;
                } else if ("c".equals(tag)) {
                    inCell = true;
                    String ref = attrs.getValue("r");
                    int parsedCol = parseColIndex(ref);
                    if (parsedCol >= 0) {
                        cellColIndex = parsedCol;
                    } else {
                        cellColIndex = nextColIndex;
                    }
                    nextColIndex = cellColIndex + 1;
                    cellType = attrs.getValue("t");
                    cellStyleIndex = -1;
                    String sAttr = attrs.getValue("s");
                    if (sAttr != null) {
                        try {
                            cellStyleIndex = Integer.parseInt(sAttr);
                        } catch (NumberFormatException ignored) { }
                    }
                    textBuf.setLength(0);
                    inV = false;
                    inIs = false;
                    inT = false;
                } else if ("v".equals(tag) && inCell) {
                    inV = true;
                    textBuf.setLength(0);
                } else if ("is".equals(tag) && inCell) {
                    inIs = true;
                    textBuf.setLength(0);
                } else if ("t".equals(tag) && inIs) {
                    inT = true;
                } else if ("mergeCell".equals(tag)) {
                    String ref = attrs.getValue("ref");
                    CellRange range = parseRange(ref);
                    if (range != null) {
                        sheet.addMergedRegion(range);
                    }
                }
            }

            @Override
            public void characters(char[] ch, int start, int length) {
                if (inV || inT) {
                    textBuf.append(ch, start, length);
                }
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                String tag = stripPrefix(qName);
                if ("v".equals(tag)) {
                    inV = false;
                } else if ("t".equals(tag)) {
                    inT = false;
                } else if ("is".equals(tag)) {
                    inIs = false;
                } else if ("c".equals(tag) && inCell) {
                    if (currentRow != null && cellColIndex >= 0) {
                        CellValue val = resolveCellValue(cellType, cellStyleIndex, textBuf.toString(),
                                sharedStrings, dateStyles);
                        if (val != null) {
                            currentRow.put(cellColIndex, val);
                        }
                    }
                    inCell = false;
                } else if ("row".equals(tag)) {
                    currentRow = null;
                }
            }
        });
        return sheet;
    }

    private static CellValue resolveCellValue(String cellType, int styleIndex, String rawText,
                                              List<String> sharedStrings, Set<Integer> dateStyles) {
        if ("inlineStr".equals(cellType)) {
            return CellValue.ofString(rawText);
        }
        if ("str".equals(cellType)) {
            return CellValue.ofString(rawText);
        }
        if (rawText == null || rawText.isEmpty()) {
            return null;
        }
        if ("s".equals(cellType)) {
            try {
                int idx = Integer.parseInt(rawText.trim());
                if (idx >= 0 && idx < sharedStrings.size()) {
                    return CellValue.ofString(sharedStrings.get(idx));
                }
            } catch (NumberFormatException ignored) { }
            return null;
        }
        if ("b".equals(cellType)) {
            return CellValue.ofBoolean("1".equals(rawText.trim()) || "true".equalsIgnoreCase(rawText.trim()));
        }
        if ("e".equals(cellType)) {
            return null;
        }
        // Default or "n" (numeric)
        try {
            double num = Double.parseDouble(rawText.trim());
            boolean isDate = styleIndex >= 0 && dateStyles.contains(styleIndex);
            return CellValue.ofNumeric(num, isDate);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static CellRange parseRange(String ref) {
        if (ref == null || ref.isEmpty()) return null;
        int colon = ref.indexOf(':');
        if (colon < 0) return null;
        String start = ref.substring(0, colon).trim();
        String end = ref.substring(colon + 1).trim();
        int r1 = parseRowIndex(start);
        int c1 = parseColIndex(start);
        int r2 = parseRowIndex(end);
        int c2 = parseColIndex(end);
        if (r1 < 0 || c1 < 0 || r2 < 0 || c2 < 0) return null;
        return new CellRange(Math.min(r1, r2), Math.max(r1, r2), Math.min(c1, c2), Math.max(c1, c2));
    }

    private static String stripPrefix(String qName) {
        if (qName == null) return "";
        int idx = qName.indexOf(':');
        return idx >= 0 ? qName.substring(idx + 1) : qName;
    }

    static final class BoundedInputStream extends InputStream {
        private final InputStream delegate;
        private final long maxBytes;
        private long readSoFar;

        BoundedInputStream(InputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            if (readSoFar + 1 > maxBytes) {
                throw new IOException("Файл расписания превышает допустимый размер ("
                        + maxBytes + " байт) — разбор остановлен");
            }
            int b = delegate.read();
            if (b != -1) readSoFar++;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len <= 0) return delegate.read(b, off, len);
            long remaining = maxBytes - readSoFar;
            if (remaining <= 0) {
                if (delegate.read() != -1) {
                    throw new IOException("Файл расписания превышает допустимый размер ("
                            + maxBytes + " байт) — разбор остановлен");
                }
                return -1;
            }
            int toRead = (int) Math.min(len, remaining);
            int n = delegate.read(b, off, toRead);
            if (n > 0) readSoFar += n;
            return n;
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
