const FILES = import.meta.glob<string>('./assets/products/*.webp', { eager: true, query: '?url', import: 'default' })

/** Decorative: the product's name is always next to it. Products without a picture of their own get a box. */
export function ProductImage({ name, size = 'card' }: { name: string | null; size?: 'small' | 'card' | 'large' }) {
  const src = FILES[`./assets/products/${name}.webp`] ?? FILES['./assets/products/box.webp']
  return (
    <span className={`picture picture-${size}`}>
      <img src={src} alt="" width="256" height="256" loading="lazy" />
    </span>
  )
}
