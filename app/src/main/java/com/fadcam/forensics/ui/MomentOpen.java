package com.fadcam.forensics.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.ui.ImageViewerActivity;

/** A moment's picture in the viewer, with its other pictures and the way to its film. */
final class MomentOpen {
    private MomentOpen() {}

    static Intent intent(Context c, ForensicsSnapshotWithMedia row, boolean filmGone) {
        Intent i = new Intent(c, ImageViewerActivity.class)
                .setData(Uri.parse(row.imageUri))
                .putExtra(ImageViewerActivity.EXTRA_OPEN_AT_MS, Math.max(0L, row.timelineMs))
                .putExtra(ImageViewerActivity.EXTRA_MOMENT, ForensicsGalleryAdapter.safe(row.eventUid))
                .putExtra(ImageViewerActivity.EXTRA_EVENT_TYPE, ForensicsGalleryAdapter.safe(row.eventType))
                .putExtra(ImageViewerActivity.EXTRA_CLASS_NAME, ForensicsGalleryAdapter.safe(row.className))
                .putExtra(ImageViewerActivity.EXTRA_CONFIDENCE, row.confidence)
                .putExtra(ImageViewerActivity.EXTRA_CAPTURED_AT, row.capturedEpochMs)
                .putExtra(ImageViewerActivity.EXTRA_SOURCE_LABEL, ForensicsGalleryAdapter.deriveDisplayName(row))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (row.mediaUri != null && !row.mediaUri.isEmpty() && !filmGone) i.putExtra(ImageViewerActivity.EXTRA_SOURCE_VIDEO_URI, row.mediaUri);
        return i;
    }
}
