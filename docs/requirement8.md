# Requirement 8: Cancel Compression During Execution

**Original Text:**
> إمكانية إلغاء عملية الضغط أثناء التنفيذ

**Translation:** Ability to cancel the compression process during execution.

---

## Code Overview

Cancellation is handled through the `SwingWorker` framework — a built-in Java mechanism for cancelling background tasks.

---

## 8.1 Cancel Button

**File:** `src/ui/CompressionPanel.java`

```java
// Line 238-239: Button creation
cancelBtn = btn("Cancel", CANCEL_BG);  // red button
cancelBtn.setVisible(false);            // hidden by default

// Line 254: Action listener
cancelBtn.addActionListener(e -> cancelCompression());
```

The cancel button is **hidden** until compression starts, then shown:
```java
// In startCompression(), line 454
cancelBtn.setVisible(true);
```

---

## 8.2 The cancelCompression() Method

**File:** `src/ui/CompressionPanel.java`, line 583

```java
private void cancelCompression() {
    if (compressionWorker != null && !compressionWorker.isDone()) {
        compressionWorker.cancel(true);   // mayInterruptIfRunning = true
        cancelBtn.setVisible(false);
    }
}
```

`SwingWorker.cancel(true)` does two things:
1. Calls `Thread.interrupt()` on the worker thread (so blocking operations throw `InterruptedException`)
2. Sets the `isCancelled()` flag to `true` — checked by the worker code

---

## 8.3 How the Worker Checks for Cancellation

**File:** `src/ui/CompressionPanel.java`, inside `doInBackground()` (line 478)

```java
protected byte[] doInBackground() throws Exception {
    for (int b = 0; b < numBlocks; b++) {
        if (isCancelled()) return null;   // ← check at start of each block
        // ... compress block ...
    }
    // ...
}
```

The cancellation check happens **between blocks** — at most one block's worth of work is wasted.

---

## 8.4 How the UI Reacts to Cancellation

**File:** `src/ui/CompressionPanel.java`, inside `done()` (line 518)

```java
protected void done() {
    cancelBtn.setVisible(false);
    try {
        if (isCancelled()) {
            statusLabel.setText("Cancelled");
            progressBar.setVisible(false);
            return;                    // exit — don't process results
        }
        // ... normal completion handling ...
    } catch (Exception e) {
        statusLabel.setText("Error: " + e.getMessage());
        progressBar.setVisible(false);
        enableAll(true);              // re-enable buttons
    } finally {
        compressBtn.setEnabled(true);  // always re-enable compress
    }
}
```

When cancelled:
- `cancelBtn` is hidden
- `statusLabel` shows "Cancelled"
- `progressBar` is hidden
- `compressBtn` is re-enabled
- The compressed data is **discarded** (the `return` skips result processing)
