BEGIN;
CREATE TABLE IF NOT EXISTS public.shipments (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 reference uuid UNIQUE NOT NULL DEFAULT gen_random_uuid(),
 route_id bigint NOT NULL REFERENCES public.routes(route_id),
 cargo varchar(120) NOT NULL CHECK(length(trim(cargo))>0),
 tonnes numeric NOT NULL CHECK(tonnes>0),
 departure timestamptz NOT NULL, eta timestamptz NOT NULL CHECK(eta>departure),
 status text NOT NULL DEFAULT 'Planned' CHECK(status IN ('Planned','Dispatched','In transit','Delayed','Delivered','Cancelled')),
 version integer NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS public.shipment_events (
 shipment_id bigint REFERENCES public.shipments(id),
 version integer NOT NULL, status text NOT NULL, note varchar(300) NOT NULL,
 recorded_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(shipment_id,version)
);
COMMIT;