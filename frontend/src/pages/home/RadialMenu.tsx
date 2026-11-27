// frontend/src/pages/home/RadialMenu.tsx
import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";

import { radialMenuStyles as s } from "./radialMenu.styles";
import css from "./radialMenu.module.css";

type MenuItem = {
    label: string;
    to: string;
    icon: string;
};

const MENU: MenuItem[] = [
    { label: "Профиль", to: "/profile", icon: "👤" },
    { label: "Афиша", to: "/schedule", icon: "📅" },
    { label: "Расписание", to: "/schedule-2", icon: "🗓" },
    { label: "Магазин", to: "/shop", icon: "🛒" },
    { label: "Участники", to: "/members", icon: "🥊" },
];

const VIEWBOX_SIZE = 340;
const CENTER = VIEWBOX_SIZE / 2;
const R_OUTER = 160;
const R_INNER = 86;
const CONTENT_R = Math.round(R_INNER + (R_OUTER - R_INNER) * 0.46);
const CONTENT_W = 104;
const CONTENT_H = 72;
const SLICE_DEG = 360 / MENU.length;

const SLICE_FILL = "rgba(5, 10, 20, 0.08)";
const SLICE_HOVER_FILL = "rgba(78, 163, 255, 0.10)";
const SLICE_PRESSED_FILL = "rgba(78, 163, 255, 0.18)";
const SLICE_STROKE = "rgba(255, 255, 255, 0.24)";
const SLICE_ACTIVE_STROKE = "rgba(100, 178, 255, 0.72)";

function polar(cx: number, cy: number, r: number, deg: number) {
    const rad = (deg * Math.PI) / 180;
    return { x: cx + r * Math.cos(rad), y: cy + r * Math.sin(rad) };
}

function donutSlicePath(
    cx: number,
    cy: number,
    rOuter: number,
    rInner: number,
    startDeg: number,
    endDeg: number,
) {
    const sDeg = startDeg - 90;
    const eDeg = endDeg - 90;

    const p1 = polar(cx, cy, rOuter, sDeg);
    const p2 = polar(cx, cy, rOuter, eDeg);
    const p3 = polar(cx, cy, rInner, eDeg);
    const p4 = polar(cx, cy, rInner, sDeg);

    const large = endDeg - startDeg > 180 ? 1 : 0;

    return [
        `M ${p1.x} ${p1.y}`,
        `A ${rOuter} ${rOuter} 0 ${large} 1 ${p2.x} ${p2.y}`,
        `L ${p3.x} ${p3.y}`,
        `A ${rInner} ${rInner} 0 ${large} 0 ${p4.x} ${p4.y}`,
        "Z",
    ].join(" ");
}

function splitLabel(label: string): { line1: string; line2?: string } {
    const trimmed = label.trim();
    if (!trimmed) return { line1: "" };

    // В wheel лучше, когда заголовок короткий и плотный.
    if (trimmed.length <= 10) return { line1: trimmed };

    const parts = trimmed.split(/\s+/g).filter(Boolean);
    if (parts.length >= 2) {
        const mid = Math.ceil(parts.length / 2);
        return {
            line1: parts.slice(0, mid).join(" "),
            line2: parts.slice(mid).join(" "),
        };
    }

    return { line1: trimmed };
}

export function RadialMenu({ trainer = false }: { trainer?: boolean }) {
    const navigate = useNavigate();

    const [pressedIndex, setPressedIndex] = useState<number | null>(null);
    const [hoveredIndex, setHoveredIndex] = useState<number | null>(null);

    const slices = useMemo(() => {
        return MENU.map((item, i) => {
            const start = i * SLICE_DEG;
            const end = start + SLICE_DEG;
            const mid = start + SLICE_DEG / 2;

            const pos = polar(CENTER, CENTER, CONTENT_R, mid - 90);

            return {
                item,
                path: donutSlicePath(CENTER, CENTER, R_OUTER, R_INNER, start, end),
                contentBox: {
                    x: pos.x - CONTENT_W / 2,
                    y: pos.y - CONTENT_H / 2,
                    w: CONTENT_W,
                    h: CONTENT_H,
                },
                labelLines: splitLabel(trainer && item.to === "/schedule-2" ? "Тренерская" : item.label),
            };
        });
    }, [trainer]);

    const activeIndex = pressedIndex ?? hoveredIndex;

    function clearStates() {
        setPressedIndex(null);
        setHoveredIndex(null);
    }

    return (
        <div className={css.root} style={s.root}>
            <svg
                width="100%"
                height="100%"
                viewBox={`0 0 ${VIEWBOX_SIZE} ${VIEWBOX_SIZE}`}
                style={s.svg}
                onPointerLeave={clearStates}
            >
                <defs>
                    <radialGradient id="activeGlow" cx="50%" cy="50%" r="70%">
                        <stop offset="0%" stopColor="rgba(78,163,255,0.16)" />
                        <stop offset="100%" stopColor="rgba(78,163,255,0.00)" />
                    </radialGradient>
                </defs>

                <circle
                    cx={CENTER}
                    cy={CENTER}
                    r={R_OUTER + 5}
                    fill="rgba(5, 10, 20, 0.06)"
                    stroke="rgba(255, 255, 255, 0.18)"
                    strokeWidth={1}
                    pointerEvents="none"
                />

                {slices.map((it, i) => {
                    const isActive = activeIndex === i;
                    const isPressed = pressedIndex === i;

                    const fill = isPressed
                        ? SLICE_PRESSED_FILL
                        : isActive
                            ? SLICE_HOVER_FILL
                            : SLICE_FILL;

                    const stroke = isActive ? SLICE_ACTIVE_STROKE : SLICE_STROKE;

                    return (
                        <g key={it.item.to}>
                            <path
                                d={it.path}
                                fill={fill}
                                stroke={stroke}
                                strokeWidth={1}
                                data-testid={`radial-menu-segment-${i}`}
                                onPointerEnter={() => setHoveredIndex(i)}
                                onPointerLeave={() => {
                                    setHoveredIndex(null);
                                    setPressedIndex(null);
                                }}
                                onPointerDown={() => setPressedIndex(i)}
                                onPointerUp={() => {
                                    setPressedIndex(null);
                                    navigate(it.item.to);
                                }}
                                style={s.slice}
                            />

                            {isActive && <path d={it.path} fill="url(#activeGlow)" pointerEvents="none" />}

                            {/* Контент сегмента рисуем через foreignObject, чтобы аккуратно выровнять иконку + текст.
                               pointerEvents выключаем, чтобы клики всегда ловил path сегмента. */}
                            <foreignObject
                                x={it.contentBox.x}
                                y={it.contentBox.y}
                                width={it.contentBox.w}
                                height={it.contentBox.h}
                                pointerEvents="none"
                            >
                                <div
                                    xmlns="http://www.w3.org/1999/xhtml"
                                    className={`${css.segmentBox} ${isActive ? css.segmentBoxActive : ""}`}
                                >
                                    <div className={css.segmentIcon}>{it.item.icon}</div>

                                    <div className={css.segmentText}>
                                        <div className={css.segmentLine}>{it.labelLines.line1}</div>
                                        {it.labelLines.line2 && (
                                            <div className={css.segmentLine}>{it.labelLines.line2}</div>
                                        )}
                                    </div>
                                </div>
                            </foreignObject>
                        </g>
                    );
                })}

                <circle
                    cx={CENTER}
                    cy={CENTER}
                    r={R_INNER}
                    fill="rgba(5, 10, 20, 0.10)"
                    stroke="rgba(255, 255, 255, 0.24)"
                    strokeWidth={1}
                    pointerEvents="none"
                />

                <foreignObject
                    x={CENTER - (R_INNER - 20)}
                    y={CENTER - (R_INNER - 20)}
                    width={(R_INNER - 20) * 2}
                    height={(R_INNER - 20) * 2}
                >
                    <div xmlns="http://www.w3.org/1999/xhtml" className={css.centerWrap}>
                        <button type="button" onClick={() => navigate("/about")} className={css.centerButton}>
                            О нас
                        </button>
                    </div>
                </foreignObject>
            </svg>
        </div>
    );
}

export default RadialMenu;
