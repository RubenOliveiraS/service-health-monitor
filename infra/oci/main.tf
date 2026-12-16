locals {
  compartment_id = coalesce(var.compartment_ocid, var.tenancy_ocid)
  # How IAM policies name the place where the resources are.
  policy_location = var.compartment_ocid == null ? "tenancy" : "compartment id ${var.compartment_ocid}"
}
