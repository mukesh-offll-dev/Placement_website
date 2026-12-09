package com.gces.placementcell.service;

/** CSV cell escaping, with spreadsheet formula injection neutralised. */
final class Csv {

    private Csv() {
    }

    static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String clean = value.toString().replace("\r", " ").replace("\n", " ");
        if (!clean.isEmpty() && "=+-@\t".indexOf(clean.charAt(0)) >= 0) {
            clean = "'" + clean;
        }
        if (clean.contains(",") || clean.contains("\"") || clean.contains(";") || clean.startsWith("'")) {
            return "\"" + clean.replace("\"", "\"\"") + "\"";
        }
        return clean;
    }
}
