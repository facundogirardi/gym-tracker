import { useEffect, useState } from "react";

/** Campo numérico que acepta coma decimal ("82,5") y no pelea con lo que se está tipeando. */
export function NumInput({ value, onChange, decimals = 2, placeholder, label, className }: {
  value: number;
  onChange: (v: number) => void;
  decimals?: number;
  placeholder?: string;
  label: string;
  className?: string;
}) {
  const show = (v: number) => (v ? String(v).replace(".", ",") : "");
  const [text, setText] = useState(show(value));
  useEffect(() => {
    setText((t) => (parse(t) === value ? t : show(value)));
  }, [value]);
  return (
    <input
      className={className}
      inputMode={decimals ? "decimal" : "numeric"}
      aria-label={label}
      placeholder={placeholder}
      value={text}
      onFocus={(e) => e.target.select()}
      onChange={(e) => {
        const t = e.target.value.replace(/[^\d.,-]/g, "");
        setText(t);
        const v = parse(t);
        if (!Number.isNaN(v)) onChange(decimals ? Math.round(v * 10 ** decimals) / 10 ** decimals : Math.round(v));
      }}
    />
  );
}

function parse(t: string) {
  if (t.trim() === "") return 0;
  return Number(t.replace(",", "."));
}
