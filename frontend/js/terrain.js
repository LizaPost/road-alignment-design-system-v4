/* ------------------------------------------------------------------------------------------
Terrain rendering and topographic visualization
- clears previous terrain drawings before rendering updated data
- draws TIN triangles when triangulation is enabled
- draws survey points and their elevation labels
- draws contour polylines
------------------------------------------------------------------------------------------*/

import { COLORS, STYLES, SVG_NS, CONTOURS, LABELS } from "./config.js";
import { toSvgX, toSvgY } from "./coordinateTransform.js";

export function drawTerrain(points, triangles, contours, showTriangles=false) {

    const terrainLayer = document.getElementById("terrainLayer");
    const contourLayer = document.getElementById("contourLayer");
    const pointLayer = document.getElementById("pointLayer");

    // clears previous terrain drawing
    terrainLayer.innerHTML = "";
    contourLayer.innerHTML = "";
    pointLayer.innerHTML = "";

    // stops if no survey data available
    if (!Array.isArray(points) || points.length === 0) {
        return;
    }

    // draw TIN in case it's requested
    if (showTriangles && triangles) {
        drawTriangles(triangles, toSvgX, toSvgY);
    }

    drawPoints(points, toSvgX, toSvgY);
    drawContours(contours, toSvgX, toSvgY);
}

// draws edges of TIN
function drawTriangles(triangles, convertX, convertY) {

    const layer = document.getElementById("terrainLayer");

    triangles.forEach(triangle => {
        const trianglePoints = [triangle.a, triangle.b, triangle.c];

        for (let i = 0; i < 3; i++) {
            const point1 = trianglePoints[i];
            const point2 = trianglePoints[(i + 1) % 3];
            const line = document.createElementNS(SVG_NS, "line");

            line.setAttribute("x1", convertX(point1.x));
            line.setAttribute("y1", convertY(point1.y));
            line.setAttribute("x2", convertX(point2.x));
            line.setAttribute("y2", convertY(point2.y));
            line.setAttribute("stroke", COLORS.tin);
            line.setAttribute("stroke-width", STYLES.tinLineWidth);

            layer.appendChild(line);
        }
    });
}

// draws survey points and their elevation labels
function drawPoints(points, convertX, convertY) {

    const layer = document.getElementById("pointLayer");

    points.forEach(point => {
        const x = convertX(point.x);
        const y = convertY(point.y);
        const circle = document.createElementNS(SVG_NS, "circle");

        circle.setAttribute("cx", convertX(point.x));
        circle.setAttribute("cy", convertY(point.y));
        circle.setAttribute("r", STYLES.surveyPointRadius);
        circle.setAttribute("fill", COLORS.terrainPoint);

        layer.appendChild(circle);

        // elevation label
        const elevationLabel = document.createElementNS(SVG_NS, "text");

        elevationLabel.setAttribute("x", x + LABELS.surveyOffsetX);
        elevationLabel.setAttribute("y", y - LABELS.surveyOffsetY);
        elevationLabel.setAttribute("font-size", STYLES.surveyLabelFontSize);
        elevationLabel.setAttribute("fill", COLORS.terrainElevationLabel);
        elevationLabel.textContent = Number(point.z).toFixed(2);

        layer.appendChild(elevationLabel);
    });
}

// draws contour polylines and labels every fifth-meter index contour
function drawContours(contours, convertX, convertY) {

    const layer = document.getElementById("contourLayer");

    contours.forEach(contour => {

        if(!contour.points || contour.points.length < 2) {
            return;
        }

        const polyline = document.createElementNS( SVG_NS, "polyline" );
        const screenPoints = contour.points.map(point => ({ x: convertX(point.x), y: convertY(point.y) }));

        // every 5th contour is an index contour
        const isIndexContour = Math.abs(contour.elevation % CONTOURS.indexInterval) < 0.000001;
        polyline.setAttribute( "points", screenPoints.map(point => `${point.x},${point.y}`).join(" ") );
        polyline.setAttribute("fill", "none");
        polyline.setAttribute("stroke", COLORS.contour);
        polyline.setAttribute("stroke-linejoin", "round");
        polyline.setAttribute("stroke-linecap", "round");
        polyline.setAttribute( "stroke-width", isIndexContour ? STYLES.indexContourLineWidth : STYLES.contourLineWidth );

        layer.appendChild(polyline);
    });
}