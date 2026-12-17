/*--------------------------------------------------------------------------------
Manages zooming and panning in the Terrain Plan
- Zoom in and out using toolbar buttons
- Zoom toward the mouse cursor using the mouse wheel
- Pan the terrain by dragging
- Reset the view using Fit to View
--------------------------------------------------------------------------------*/
import { TERRAIN_VIEWPORT } from "./config.js";

export function setupTerrainViewport() {
    const svg = document.getElementById("terrainSvg");
    const viewport = document.getElementById("viewport");

    const zoomInButton = document.getElementById("zoomInButton");
    const zoomOutButton = document.getElementById("zoomOutButton");
    const fitButton = document.getElementById("fitTerrainButton");

    if (!svg || !viewport) {
        console.error("Terrain SVG or viewport group was not found.");
        return;
    }

    // current navigation state
    let scale = 1;
    let translateX = 0;
    let translateY = 0;

    // drag state
    let isDragging = false;
    let dragMoved = false;
    let startX = 0;
    let startY = 0;
    let originalX = 0;
    let originalY = 0;

    // convert browser mouse coordinates to SVG coordinates
    function getSvgPosition(event) {
        const point = svg.createSVGPoint();

        point.x = event.clientX;
        point.y = event.clientY;

        return point.matrixTransform(svg.getScreenCTM().inverse());
    }

    // update the shared viewport transformation
    function updateViewport() {
        viewport.setAttribute(
            "transform",
            `translate(${translateX} ${translateY}) scale(${scale})`
        );
    }

    // zoom around a specific svg position
    function zoomAt(position, factor) {
        const newScale = Math.max(
            TERRAIN_VIEWPORT.minZoom,
            Math.min(TERRAIN_VIEWPORT.maxZoom, scale * factor)
        );

        // do nothing if the zoom limit has been reached
        if (newScale === scale) {
            return;
        }

        // keep the position under the cursor stationary
        const ratio = newScale / scale;

        translateX = position.x - (position.x - translateX) * ratio;
        translateY = position.y - (position.y - translateY) * ratio;

        scale = newScale;
        updateViewport();
    }

    // zoom buttons use the center of the visible svg
    function zoomAtCenter(factor) {
        const bounds = svg.viewBox.baseVal;

        zoomAt(
            {
                x: bounds.x + bounds.width / 2,
                y: bounds.y + bounds.height / 2
            },
            factor
        );
    }

    zoomInButton?.addEventListener("click", () => {
        zoomAtCenter(TERRAIN_VIEWPORT.zoomFactor);
    });

    zoomOutButton?.addEventListener("click", () => {
        zoomAtCenter(1 / TERRAIN_VIEWPORT.zoomFactor);
    });

    // reset to the original full-survey view
    fitButton?.addEventListener("click", () => {
        scale = 1;
        translateX = 0;
        translateY = 0;

        updateViewport();
    });

    // zoom toward the pointer position
    svg.addEventListener("wheel", event => {
        event.preventDefault();

        const position = getSvgPosition(event);
        const factor = event.deltaY < 0
            ? TERRAIN_VIEWPORT.zoomFactor
            : 1 / TERRAIN_VIEWPORT.zoomFactor;

        zoomAt(position, factor);
    }, { passive: false });

    // start panning when the user presses the mouse button
    svg.addEventListener("pointerdown", event => {
        if (event.button !== 0) {
            return;
        }

        const position = getSvgPosition(event);

        isDragging = true;
        dragMoved = false;

        startX = position.x;
        startY = position.y;

        originalX = translateX;
        originalY = translateY;

        svg.dataset.panMoved = "false";
        svg.setPointerCapture(event.pointerId);
    });

    // move the viewport while dragging
    svg.addEventListener("pointermove", event => {
        if (!isDragging) {
            return;
        }

        const position = getSvgPosition(event);
        const dx = position.x - startX;
        const dy = position.y - startY;

        if (Math.abs(dx) > 2 || Math.abs(dy) > 2) {
            dragMoved = true;
        }

        translateX = originalX + dx;
        translateY = originalY + dy;

        updateViewport();
    });

    // end panning
    function stopDragging() {
        if (!isDragging) {
            return;
        }

        isDragging = false;

        svg.dataset.panMoved = String(dragMoved);

        svg.style.cursor = "grab";
    }

    svg.addEventListener("pointerup", stopDragging);
    svg.addEventListener("pointercancel", stopDragging);

    svg.addEventListener("pointerleave", () => {
        if (!isDragging) {
            svg.style.cursor = "grab";
        }
    });

    svg.style.cursor = "grab";
}