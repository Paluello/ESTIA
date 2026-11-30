/*
 * Il QR come SVG vettoriale ad alto contrasto. La matrice viene da
 * @estia/contracts, che la condivide con la CLI di amministrazione.
 */

import { createQrMatrix } from "@estia/contracts";

import { t } from "../lingua.js";

export interface QrCodeProps {
  value: string;
  size?: number;
  className?: string;
  title?: string;
}

export function QrCode({
  value,
  size = 200,
  className,
  title = t("qr.titolo"),
}: QrCodeProps): React.ReactElement {
  if (!value) {
    return <div style={{ width: size, height: size }} />;
  }

  let matrix: boolean[][] = [];
  try {
    matrix = createQrMatrix(value);
  } catch {
    return <div style={{ width: size, height: size }} />;
  }

  const moduleCount = matrix.length;
  const padding = 2; // Quiet zone
  const totalSize = moduleCount + padding * 2;

  let pathData = "";
  for (let r = 0; r < moduleCount; r++) {
    const row = matrix[r];
    if (row === undefined) continue;
    for (let c = 0; c < moduleCount; c++) {
      if (row[c]) {
        pathData += `M${c + padding},${r + padding}h1v1h-1z `;
      }
    }
  }

  return (
    <svg
      aria-label={title}
      className={className}
      height={size}
      role="img"
      style={{
        background: "#ffffff",
        borderRadius: "var(--radius-md, 8px)",
        display: "block",
        maxWidth: "100%",
        padding: "8px",
      }}
      viewBox={`0 0 ${totalSize} ${totalSize}`}
      width={size}
      xmlns="http://www.w3.org/2000/svg"
    >
      <title>{title}</title>
      <rect fill="#ffffff" height={totalSize} width={totalSize} x={0} y={0} />
      <path d={pathData} fill="#000000" />
    </svg>
  );
}
