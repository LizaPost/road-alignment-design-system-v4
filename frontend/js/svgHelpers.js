/* ------------------------------------------------------------------------------------------
Provides reusable utilities for longitudinal profile
------------------------------------------------------------------------------------------ */

import { SVG_NS } from "./config.js";

/* ----------------------------- svg element creation ------------------------------------ */
export function createSvgElement(tagName, attributes = {}) {
    const element = document.createElementNS(SVG_NS, tagName);

    Object.entries(attributes).forEach(([name, value]) => {
        element.setAttribute(name, String(value));
    });

    return element;
}

/* ------------------------------- svg text creation ------------------------------------- */
export function addText(parent, x, y, content, attributes = {}) {
    const text = createSvgElement("text", {
        x,
        y,
        ...attributes
    });

    text.textContent = content;
    parent.appendChild(text);

    return text;
}

/* ------------------------- profile coordinate conversion -------------------------------- */
export function getProfileX(station, dimensions) {

    return dimensions.plotLeft + (station - dimensions.startStation) * dimensions.horizontalScale;
}

export function getProfileY(elevation, dimensions) {
    const elevationRange =
        dimensions.maxElevation - dimensions.minElevation;

    return dimensions.plotBottom -
        ((elevation - dimensions.minElevation) / elevationRange) *
        dimensions.plotHeight;
}