BEGIN;
CREATE TABLE IF NOT EXISTS public.inventory_items (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 product varchar(100) NOT NULL,
 sku varchar(100) NOT NULL,
 warehouse varchar(100) NOT NULL,
 stock integer NOT NULL CHECK(stock>=0),
 reorder integer NOT NULL CHECK(reorder>=0),
 price numeric(14,2) NOT NULL CHECK(price>=0),
 version integer NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS inventory_location_sku ON public.inventory_items(lower(warehouse),lower(sku));
COMMIT;