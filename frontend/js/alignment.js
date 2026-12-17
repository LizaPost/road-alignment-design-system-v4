/* ------------------------------------------------------------------------------------------
Renders generated road alignment alternatives on the terrain plan
- provides consistent color for each alignment alternative
- draws each alternative as a separate svg polyline
- preserves alternative IDs for future interactions
------------------------------------------------------------------------------------------*/

import { SVG_NS, COLORS, STYLES } from "./config.js";
import { toSvgX, toSvgY } from "./coordinateTransform.js";

// returns color of an alternative
export function getAlignmentColor(index) {
    return COLORS.alignments[index % COLORS.alignments.length];
}

// draws all generated alternatives on the terrain plan
export function drawAlignmentAlternatives(alternatives) {

    const svg = document.getElementById("terrainSvg");

    // find or create SVG layer for alignment alternatives
    let layer = document.getElementById("alignmentLayer");

    // create the alignment layer if it doesn't exist
    if (!layer) {
        layer = document.createElementNS(SVG_NS, "g");
        layer.setAttribute("id", "alignmentLayer");
        svg.appendChild(layer);
    }

    layer.replaceChildren();

    // draw each alternative as a separate polyline
    alternatives.forEach((alternative, index) => {
        const points = alternative.alignmentPoints;

        if (!points || points.length < 2) {
            return;
        }

        const polyline = document.createElementNS(SVG_NS, "polyline");
        const coordinates = points.map(point => `${toSvgX(point.x)}, ${toSvgY(point.y)}`).join(" ");

        polyline.setAttribute("points", coordinates);
        polyline.setAttribute("fill", "none");
        polyline.setAttribute("stroke", getAlignmentColor(index));
        polyline.setAttribute("stroke-width", STYLES.alignmentLineWidth);
        polyline.setAttribute("stroke-linecap", "round");
        polyline.setAttribute("stroke-linejoin", "round");

        // keep alternative's identity available for future interactions
        polyline.dataset.alternativeId = alternative.id;

        layer.appendChild(polyline);
    });
}