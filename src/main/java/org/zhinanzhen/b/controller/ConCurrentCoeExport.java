package org.zhinanzhen.b.controller;

import jxl.write.Label;
import jxl.write.WritableSheet;
import jxl.write.WriteException;

final class ConCurrentCoeExport {
    private ConCurrentCoeExport() {
    }

    static int addHeader(WritableSheet sheet) throws WriteException {
        int column = sheet.getColumns();
        sheet.addCell(new Label(column, 0, "是否是con current COE", sheet.getCell(column - 1, 0).getCellFormat()));
        sheet.setColumnView(column, 26);
        return column;
    }

    static String format(String value) {
        if (value == null) {
            return "";
        }
        String flag = value.trim();
        if ("true".equalsIgnoreCase(flag) || "1".equals(flag)) {
            return "是";
        }
        if ("false".equalsIgnoreCase(flag) || "0".equals(flag)) {
            return "否";
        }
        return "";
    }
}
