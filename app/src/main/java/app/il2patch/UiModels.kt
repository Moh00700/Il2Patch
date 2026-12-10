package app.il2patch

// Small classes used by MainActivity and its extension files.

internal class HistEntry(val off: Long, val old: ByteArray, val new: ByteArray, val label: String, val time: Long = System.currentTimeMillis())

// Thrown from the analyze callback to stop the loop early (Cancel button).
internal class AnalyzeCancelled : Exception("cancelled by user")
