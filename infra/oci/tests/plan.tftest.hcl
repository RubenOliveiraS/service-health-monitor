# Checks of the plan with mocked providers: no Oracle account, credentials or network
# needed. Run with: terraform test

mock_provider "oci" {
  mock_data "oci_identity_availability_domains" {
    defaults = {
      availability_domains = [
        { name = "Xyzw:EU-MADRID-1-AD-1", id = "ocid1.availabilitydomain.oc1..ad1", compartment_id = "ocid1.tenancy.oc1..example" },
      ]
    }
  }
  mock_data "oci_core_images" {
    defaults = {
      images = [{ id = "ocid1.image.oc1..ubuntu-24-04-aarch64" }]
    }
  }
  mock_data "oci_objectstorage_namespace" {
    defaults = { namespace = "examplenamespace" }
  }
}

mock_provider "time" {}

variables {
  tenancy_ocid   = "ocid1.tenancy.oc1..example"
  region         = "eu-madrid-1"
  ssh_public_key = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIExample you@laptop"
  admin_cidr     = "203.0.113.7/32"
}

run "machine_stays_within_always_free" {
  command = plan

  assert {
    condition     = oci_core_instance.k3s.shape == "VM.Standard.A1.Flex"
    error_message = "The machine must be an Ampere A1 (ARM) instance."
  }
  assert {
    condition     = oci_core_instance.k3s.shape_config[0].ocpus == 2 && oci_core_instance.k3s.shape_config[0].memory_in_gbs == 12
    error_message = "Default size should be 2 cores and 12 GB."
  }
  assert {
    condition     = oci_core_instance.k3s.source_details[0].source_id == "ocid1.image.oc1..ubuntu-24-04-aarch64"
    error_message = "The machine must boot the Ubuntu image found for its shape."
  }
  assert {
    condition     = oci_core_instance.k3s.instance_options[0].are_legacy_imds_endpoints_disabled
    error_message = "Version 1 of the metadata service must be off."
  }
}

run "only_ssh_http_and_https_come_in" {
  command = plan

  assert {
    condition = alltrue([
      for rule in oci_core_security_list.public.ingress_security_rules :
      rule.source == var.admin_cidr if try(rule.tcp_options[0].min, null) == 22
    ])
    error_message = "SSH must be open only to admin_cidr."
  }
  assert {
    condition = toset([
      for rule in oci_core_security_list.public.ingress_security_rules :
      rule.tcp_options[0].min if rule.protocol == "6" && rule.source == "0.0.0.0/0"
    ]) == toset([80, 443])
    error_message = "Only ports 80 and 443 may be open to the internet."
  }
  assert {
    condition     = length(oci_core_default_security_list.unused.ingress_security_rules) == 0
    error_message = "The VCN's default security list must stay empty."
  }
}

run "cloud_init_installs_a_pinned_k3s" {
  command = plan

  assert {
    condition     = can(yamldecode(base64decode(oci_core_instance.k3s.metadata.user_data)))
    error_message = "The rendered cloud-init must be valid YAML."
  }
  assert {
    condition     = startswith(base64decode(oci_core_instance.k3s.metadata.user_data), "#cloud-config\n")
    error_message = "cloud-init only reads the file if it starts with #cloud-config."
  }
  assert {
    condition     = strcontains(base64decode(oci_core_instance.k3s.metadata.user_data), "INSTALL_K3S_VERSION='v1.37.4+k3s1'")
    error_message = "k3s must be installed at the pinned version."
  }
  assert {
    condition     = strcontains(base64decode(oci_core_instance.k3s.metadata.user_data), "k3s-io/k3s/v1.37.4%2Bk3s1/install.sh")
    error_message = "The installer must be the one from the same k3s release."
  }
  assert {
    condition     = yamldecode(base64decode(oci_core_instance.k3s.metadata.user_data)).write_files[2].content == filebase64("${path.module}/../../k8s/cluster/cert-manager.yaml")
    error_message = "cert-manager must be put in k3s's auto-deploy folder."
  }
  assert {
    condition     = strcontains(yamldecode(base64decode(oci_core_instance.k3s.metadata.user_data)).write_files[1].content, "secrets-encryption: true")
    error_message = "k3s must encrypt Secrets at rest."
  }
}

run "backups_are_private_write_only_and_immutable" {
  command = plan

  assert {
    condition     = oci_objectstorage_bucket.backups.access_type == "NoPublicAccess"
    error_message = "The backup bucket must not be public."
  }
  assert {
    condition     = oci_objectstorage_preauthrequest.backup_upload.access_type == "AnyObjectWrite" && oci_objectstorage_preauthrequest.backup_upload.bucket_listing_action == "Deny"
    error_message = "The cluster's URL must only be able to write."
  }
  assert {
    condition     = tonumber(one(one(oci_objectstorage_bucket.backups.retention_rules).duration).time_amount) == 30
    error_message = "Backups must be locked for 30 days."
  }
  assert {
    condition     = tonumber(one(oci_objectstorage_object_lifecycle_policy.backups.rules).time_amount) == 31
    error_message = "Backups must be deleted the day after their retention ends."
  }
  assert {
    condition     = oci_identity_policy.object_lifecycle.statements == tolist(["Allow service objectstorage-eu-madrid-1 to manage object-family in tenancy"])
    error_message = "Object Storage must be allowed to delete expired backups."
  }
}

run "policy_names_the_compartment_when_there_is_one" {
  command = plan

  variables {
    compartment_ocid = "ocid1.compartment.oc1..example"
  }

  assert {
    condition     = oci_identity_policy.object_lifecycle.statements == tolist(["Allow service objectstorage-eu-madrid-1 to manage object-family in compartment id ocid1.compartment.oc1..example"])
    error_message = "The policy must point at the compartment."
  }
  assert {
    condition     = oci_core_instance.k3s.compartment_id == "ocid1.compartment.oc1..example"
    error_message = "Everything must go to the chosen compartment."
  }
}

run "refuses_ssh_from_the_whole_internet" {
  command = plan

  variables {
    admin_cidr = "0.0.0.0/0"
  }

  expect_failures = [var.admin_cidr]
}

run "refuses_more_than_always_free" {
  command = plan

  variables {
    ocpus = 8
  }

  expect_failures = [var.ocpus]
}

run "outputs_after_apply" {
  # With mocks, apply invents the values Oracle would return.
  command = apply

  assert {
    condition     = output.ssh == "ssh ubuntu@${oci_core_instance.k3s.public_ip}"
    error_message = "The ssh output must use the machine's public address."
  }
  assert {
    condition     = strcontains(output.kubernetes_api_tunnel, "6443:127.0.0.1:6443")
    error_message = "The API must be reached through an SSH tunnel."
  }
}
