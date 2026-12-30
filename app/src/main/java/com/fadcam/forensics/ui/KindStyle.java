package com.fadcam.forensics.ui;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/** The four types Detect sorts into: name, sign and colours. */
enum KindStyle {
    PERSON(R.string.forensics_filter_person, "person", Studio.ARMED_LIGHT, Studio.ARMED),
    VEHICLE(R.string.forensics_filter_vehicle, "directions_car", Studio.ROOM_VIZ, Studio.ROOM_VIZ_DEEP),
    PET(R.string.forensics_filter_pet, "pets", Studio.ROOM_SPRITE, Studio.ROOM_SPRITE_END),
    OBJECT(R.string.forensics_filter_object, "category", Studio.INK_DIM, Studio.INK_FAINT);

    final int name;
    final String sign;
    final int from, to;

    KindStyle(int name, String sign, int from, int to) {
        this.name = name;
        this.sign = sign;
        this.from = from;
        this.to = to;
    }

    /** What is none of the others is an object. */
    static KindStyle of(String type) {
        for (KindStyle k : values()) if (k.name().equalsIgnoreCase(type)) return k;
        return OBJECT;
    }
}
