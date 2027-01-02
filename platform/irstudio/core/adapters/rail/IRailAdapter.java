package irstudio.core.adapters.rail;

import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IVec3d;

import java.util.List;

/**
 * Adapter encapsulating Immersive Railroading settings, catalogs, RailInfo construction,
 * offhand import, and 2D/3D track preview rendering.
 */
public interface IRailAdapter {
    IRailSettings defaultSettings();

    List<IRailDefinition> getTrackDefinitions();

    List<IRailGauge> getGauges();

    List<IRailBedItem> getRailBedItems();

    IRailInfo createStraightInfo(IRailSettings base, int length, IVec3d startPos, float startYaw);

    IRailInfo createCurveInfo(
            IRailSettings base,
            RailTrackType type,
            int length,
            IVec3d startPos,
            RailDirection startDir,
            float startYaw,
            IVec3d startCtrl,
            IVec3d endPos,
            RailDirection endDir,
            float endYaw,
            IVec3d endCtrl
    );

    OffhandImportResult importFromOffhand(IRailSettings current, boolean targetBedFill);

    void renderBedIcon(IGraphicsContext gg, IRailBedItem item, int x, int y);

    void renderTrackPreview(
            IGraphicsContext gg,
            IRailSettings settings,
            int x,
            int y,
            int width,
            int height,
            double previewYaw,
            double previewPitch,
            double previewZoom
    );
}
