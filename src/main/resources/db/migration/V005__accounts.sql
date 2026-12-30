BEGIN;
CREATE TABLE public.rma_users(
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 username varchar(64) UNIQUE NOT NULL,
 role text NOT NULL CHECK(role IN ('ADMIN','LOGISTICS_MANAGER','WAREHOUSE_MANAGER','CUSTOMER')),
 salt bytea NOT NULL CHECK(octet_length(salt)=16),
 password_hash bytea NOT NULL CHECK(octet_length(password_hash)=32),
 enabled boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.shipments ADD COLUMN customer_id bigint REFERENCES public.rma_users(id);
CREATE INDEX customer_shipments ON public.shipments(customer_id);
COMMIT;
