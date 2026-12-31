package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk: a red picture with its first corner bent inwards, under an effect layer and another over it (see {@link StateWalkPictureOrder}). */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOrderBendTest {
    @Test public void aBentPictureUnderAndOverAnEffectLayer() throws Exception {
        StateWalkPictureOrder w = new StateWalkPictureOrder("bend");
        int film = StateWalkPictureOrder.inverted(StateWalkMaskHand.BLUE);
        for (boolean over : new boolean[] {false, true}) {
            float x = over ? 0.75f : 0.25f;
            String name = over ? "over" : "under";
            TextOverlayItem p = StateWalkMaskHand.picture(w.project, name, StateWalkMaskHand.RED, x, 0.5f, 0.4f, over ? 9 : 3, 0, StateWalkPictureOrder.MS);
            MeshWarpSpec bend = MeshWarpSpec.lattice(1);
            bend.handles()[0] = 0.4f;
            bend.handles()[1] = 0.4f;
            p.setMesh(bend);
            w.shows("where the bent corner of the one " + name + " was", x - 0.16f, 0.34f, film);
            w.shows("the red of the one " + name, x + 0.08f, 0.58f,
                    over ? StateWalkMaskHand.RED : StateWalkPictureOrder.inverted(StateWalkMaskHand.RED));
        }
        w.shows("the film beside them", 0.5f, 0.1f, film);
        w.walk("bend");
    }
}
