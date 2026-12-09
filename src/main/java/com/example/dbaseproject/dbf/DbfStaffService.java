package com.example.dbaseproject.dbf;

import com.linuxense.javadbf.DBFDataType;
import com.linuxense.javadbf.DBFException;
import com.linuxense.javadbf.DBFField;
import com.linuxense.javadbf.DBFReader;
import com.linuxense.javadbf.DBFRow;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DbfStaffService {

    private static final Logger logger = LoggerFactory.getLogger(DbfStaffService.class);
    private static final List<String> ID_FIELD_CANDIDATES = List.of("ID", "STAFF_ID", "EMP_ID", "CODE");

    @Value("${dbf.dir:C:/college-staff-data}")
    private String dbfDir;

    @Value("${dbf.table:STAFF}")
    private String dbfTable;

    @Value("${dbf.charset:GBK}")
    private String dbfCharset;

    @PostConstruct
    public void init() {
        File dir = new File(dbfDir);
        if (!dir.exists()) {
            logger.warn("DBF directory does not exist: {}", dbfDir);
        }
        logger.info("DBF service initialized - directory: {}, table: {}, charset: {}", dbfDir, dbfTable, dbfCharset);
    }

    public List<Map<String, String>> readAllStaff() {
        File dbfFile = resolveDbfFile();
        if (dbfFile == null) {
            logger.error("DBF file not found in {} for table {}", dbfDir, dbfTable);
            return Collections.emptyList();
        }

        Charset charset = resolveCharset();
        List<Map<String, String>> staffList = new ArrayList<>();

        try (FileInputStream fis = new FileInputStream(dbfFile);
             DBFReader reader = new DBFReader(fis, charset)) {

            attachMemoFileIfPresent(dbfFile, reader);

            int fieldCount = reader.getFieldCount();
            List<DBFField> fields = new ArrayList<>(fieldCount);
            List<String> columnNames = new ArrayList<>(fieldCount);
            for (int i = 0; i < fieldCount; i++) {
                DBFField field = reader.getField(i);
                fields.add(field);
                columnNames.add(field.getName());
            }
            logger.info("Found {} columns in {}: {}", columnNames.size(), dbfFile.getName(), columnNames);

            DBFRow row;
            while ((row = reader.nextRow()) != null) {
                if (row.isDeleted()) {
                    continue;
                }
                Map<String, String> staff = new LinkedHashMap<>();
                for (int i = 0; i < fieldCount; i++) {
                    DBFField field = fields.get(i);
                    Object value = row.getObject(i);
                    staff.put(field.getName(), convertToString(value, field.getType()));
                }
                staffList.add(staff);
            }

            logger.info("Read {} staff records from {}", staffList.size(), dbfFile.getName());
            return staffList;
        } catch (DBFException | IOException e) {
            logger.error("Error reading DBF file {}: {}", dbfFile.getAbsolutePath(), e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    public List<String> getColumnNames() {
        File dbfFile = resolveDbfFile();
        if (dbfFile == null) {
            return Collections.emptyList();
        }

        try (FileInputStream fis = new FileInputStream(dbfFile);
             DBFReader reader = new DBFReader(fis, resolveCharset())) {
            int fieldCount = reader.getFieldCount();
            List<String> columnNames = new ArrayList<>(fieldCount);
            for (int i = 0; i < fieldCount; i++) {
                columnNames.add(reader.getField(i).getName());
            }
            return columnNames;
        } catch (DBFException | IOException e) {
            logger.error("Error getting column names from {}: {}", dbfFile.getAbsolutePath(), e.getMessage());
            return Collections.emptyList();
        }
    }

    public Map<String, String> getStaffById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String target = id.trim();
        List<Map<String, String>> staffList = readAllStaff();
        for (Map<String, String> staff : staffList) {
            String rowId = extractStaffId(staff);
            if (rowId != null && rowId.equals(target)) {
                return staff;
            }
        }
        return null;
    }

    public Map<String, Object> getHealthInfo() {
        File dir = new File(dbfDir);
        boolean reachable = dir.isDirectory() && dir.canRead();
        File dbfFile = reachable ? resolveDbfFile() : null;
        boolean tableFound = dbfFile != null && dbfFile.isFile();
        int columnCount = tableFound ? getColumnNames().size() : 0;
        int rowCount = tableFound ? readAllStaff().size() : 0;

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("path", dbfDir);
        info.put("reachable", reachable);
        info.put("tableFound", tableFound);
        info.put("rowCount", rowCount);
        info.put("columnCount", columnCount);
        return info;
    }

    private String extractStaffId(Map<String, String> staff) {
        for (String candidate : ID_FIELD_CANDIDATES) {
            for (Map.Entry<String, String> entry : staff.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(candidate)) {
                    return entry.getValue();
                }
            }
        }
        return staff.isEmpty() ? null : staff.values().iterator().next();
    }

    private File resolveDbfFile() {
        String baseName = dbfTable == null ? "STAFF" : dbfTable.trim();
        if (baseName.toLowerCase(Locale.ROOT).endsWith(".dbf")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        }
        String expectedName = baseName + ".dbf";

        File exact = new File(dbfDir, expectedName);
        if (exact.isFile()) {
            return exact;
        }

        File dir = new File(dbfDir);
        File[] matches = dir.listFiles((d, name) -> name.equalsIgnoreCase(expectedName));
        if (matches != null && matches.length > 0 && matches[0].isFile()) {
            return matches[0];
        }
        return null;
    }

    private void attachMemoFileIfPresent(File dbfFile, DBFReader reader) {
        String path = dbfFile.getAbsolutePath();
        String base = path.substring(0, path.length() - 4);
        for (String ext : List.of(".dbt", ".DBT", ".fpt", ".FPT")) {
            File memo = new File(base + ext);
            if (memo.isFile()) {
                reader.setMemoFile(memo);
                return;
            }
        }
    }

    private Charset resolveCharset() {
        String configured = dbfCharset == null || dbfCharset.isBlank() ? "GBK" : dbfCharset.trim();
        try {
            return Charset.forName(configured);
        } catch (IllegalCharsetNameException | UnsupportedCharsetException e) {
            logger.warn("Unsupported dbf.charset '{}', falling back to GBK", configured);
            return Charset.forName("GBK");
        }
    }

    private String convertToString(Object value, DBFDataType type) {
        if (value == null) {
            return "";
        }
        if (value instanceof Date date) {
            return new SimpleDateFormat("yyyy-MM-dd").format(date);
        }
        if (value instanceof BigDecimal bd) {
            return bd.toPlainString().trim();
        }
        if (type == DBFDataType.LOGICAL && value instanceof Boolean bool) {
            return bool ? "true" : "false";
        }
        return value.toString().trim();
    }
}
